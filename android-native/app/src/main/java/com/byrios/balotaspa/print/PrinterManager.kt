package com.byrios.balotaspa.print

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.location.LocationManagerCompat
import com.byrios.balotaspa.paperColumns
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native replacement of @delicity/capacitor-thermal-printer used by the web APK:
 * Bluetooth classic (SPP) ESC/POS printers, including generic devices that must be paired first.
 */
class PrinterManager(context: Context) {
    data class SavedPrinter(val address: String, val name: String, val paperWidth: Int)
    data class FoundDevice(val address: String, val name: String?, val bonded: Boolean, val isPrinterClass: Boolean)

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("balotaspa_printers", Context.MODE_PRIVATE)
    private val ioLock = Mutex()
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var socketAddress: String? = null
    private var receiverRegistered = false

    val found = mutableStateListOf<FoundDevice>()
    var savedPrinters by mutableStateOf(loadSaved())
        private set
    var defaultAddress by mutableStateOf(prefs.getString(KEY_DEFAULT, null))
        private set
    var scanning by mutableStateOf(false)
        private set
    var busyAddress by mutableStateOf<String?>(null)
        private set
    var connectedAddress by mutableStateOf<String?>(null)
        private set

    val defaultPrinter: SavedPrinter? get() = savedPrinters.firstOrNull { it.address == defaultAddress }

    /** Paper width used for receipts: default printer width or last selected (web default 58). */
    var paperWidth: Int
        get() = defaultPrinter?.paperWidth ?: prefs.getInt(KEY_PAPER, 58)
        set(value) {
            require(value in THERMAL_PAPER_WIDTHS) { "Ancho de papel no compatible" }
            prefs.edit().putInt(KEY_PAPER, value).apply()
            val address = defaultAddress
            if (address != null) setPaperWidth(address, value) else savedPrinters = savedPrinters.toList()
        }

    private val adapter: BluetoothAdapter?
        get() = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    val isBluetoothAvailable: Boolean get() = adapter != null
    val isBluetoothEnabled: Boolean get() = adapter?.isEnabled == true

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED
    }

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        ?: return
                    upsertFound(device)
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning = false
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun upsertFound(device: BluetoothDevice) {
        val item = try {
            FoundDevice(
                device.address,
                device.name,
                device.bondState == BluetoothDevice.BOND_BONDED,
                device.bluetoothClass?.majorDeviceClass == android.bluetooth.BluetoothClass.Device.Major.IMAGING,
            )
        } catch (_: SecurityException) {
            return
        }
        val index = found.indexOfFirst { it.address == item.address }
        if (index >= 0) found[index] = item else found.add(item)
    }

    /** Starts discovery. Returns a Spanish error message or null. Caller must have permissions and Bluetooth on. */
    @SuppressLint("MissingPermission")
    fun startScan(): String? {
        val bluetooth = adapter ?: return "Este dispositivo no dispone de Bluetooth."
        if (!hasPermissions()) return "Se necesitan permisos de dispositivos cercanos para buscar impresoras."
        if (!bluetooth.isEnabled) return "Activa Bluetooth para buscar impresoras."
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            !LocationManagerCompat.isLocationEnabled(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
        ) return "En Android 11 o anterior, activa la ubicación para buscar dispositivos Bluetooth."
        return try {
            if (!receiverRegistered) {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                }
                ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
                receiverRegistered = true
            }
            found.clear()
            bluetooth.bondedDevices.sortedBy { it.name ?: it.address }.forEach(::upsertFound)
            if (bluetooth.isDiscovering) bluetooth.cancelDiscovery()
            scanning = bluetooth.startDiscovery()
            if (scanning) null else "No se pudo iniciar la búsqueda Bluetooth."
        } catch (error: SecurityException) {
            scanning = false
            "Android negó el permiso de Bluetooth."
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        try {
            if (hasPermissions()) adapter?.cancelDiscovery()
        } catch (_: SecurityException) {
        }
        scanning = false
    }

    /** Pairs (if needed), connects and stores the device as default printer. */
    @SuppressLint("MissingPermission")
    suspend fun connect(address: String, paperWidthMm: Int? = null): SavedPrinter {
        val bluetooth = adapter ?: throw IOException("Este dispositivo no dispone de Bluetooth.")
        if (!hasPermissions()) throw IOException("Concede los permisos de Bluetooth antes de conectar.")
        busyAddress = address
        try {
            stopScan()
            val device = bluetooth.getRemoteDevice(address)
            ensureBonded(device)
            ioLock.withLock { openSocket(device) }
            val name = device.name ?: address
            val width = paperWidthMm ?: savedPrinters.firstOrNull { it.address == address }?.paperWidth ?: prefs.getInt(KEY_PAPER, 58)
            val printer = SavedPrinter(address, name, width)
            savedPrinters = savedPrinters.filterNot { it.address == address } + printer
            defaultAddress = address
            persist()
            upsertFound(device)
            return printer
        } finally {
            busyAddress = null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun ensureBonded(device: BluetoothDevice) {
        if (device.bondState == BluetoothDevice.BOND_BONDED) return
        if (device.bondState != BluetoothDevice.BOND_BONDING && !device.createBond()) {
            throw IOException("No se pudo iniciar el emparejamiento. Empareja la impresora desde Ajustes de Android.")
        }
        val bonded = withTimeoutOrNull(45_000) {
            while (device.bondState != BluetoothDevice.BOND_BONDED) {
                delay(400)
                if (device.bondState == BluetoothDevice.BOND_NONE) return@withTimeoutOrNull false
            }
            true
        }
        if (bonded != true) {
            throw IOException("No se completó el emparejamiento. Prueba el PIN 0000 o 1234 y vuelve a intentarlo.")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun openSocket(device: BluetoothDevice) = withContext(Dispatchers.IO) {
        closeSocket()
        val attempts = listOf<() -> BluetoothSocket>(
            { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            {
                device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            },
        )
        var lastError: Exception? = null
        for (attempt in attempts) {
            var candidate: BluetoothSocket? = null
            try {
                candidate = attempt()
                candidate.connect()
                socket = candidate
                socketAddress = device.address
                withContext(Dispatchers.Main) { connectedAddress = device.address }
                return@withContext
            } catch (error: Exception) {
                lastError = error
                try { candidate?.close() } catch (_: IOException) {}
            }
        }
        Log.w("BalotasPa", "No se pudo conectar la impresora", lastError)
        throw IOException("No se pudo conectar. Verifica que la impresora esté encendida y admita Bluetooth clásico ESC/POS.")
    }

    private fun closeSocket() {
        try { socket?.close() } catch (_: IOException) {}
        socket = null
        socketAddress = null
    }

    fun disconnect() {
        closeSocket()
        connectedAddress = null
    }

    fun setDefault(address: String) {
        defaultAddress = address
        persist()
    }

    fun setPaperWidth(address: String, width: Int) {
        require(width in THERMAL_PAPER_WIDTHS) { "Ancho de papel no compatible" }
        savedPrinters = savedPrinters.map { if (it.address == address) it.copy(paperWidth = width) else it }
        prefs.edit().putInt(KEY_PAPER, width).apply()
        persist()
    }

    fun forget(address: String) {
        if (socketAddress == address) disconnect()
        savedPrinters = savedPrinters.filterNot { it.address == address }
        if (defaultAddress == address) defaultAddress = null
        persist()
    }

    /** Sends raw ESC/POS bytes to [address] (default printer if null), reconnecting when needed. */
    @SuppressLint("MissingPermission")
    suspend fun printBytes(bytes: ByteArray, address: String? = null) {
        val target = address ?: defaultAddress
            ?: throw IOException("Selecciona una impresora desde Configuración > Dispositivos.")
        if (!hasPermissions()) throw IOException("Concede los permisos de Bluetooth para imprimir.")
        val bluetooth = adapter ?: throw IOException("Este dispositivo no dispone de Bluetooth.")
        if (!bluetooth.isEnabled) throw IOException("Activa Bluetooth para imprimir.")
        ioLock.withLock {
            withContext(Dispatchers.IO) {
                repeat(2) { attempt ->
                    try {
                        if (socket == null || socketAddress != target || socket?.isConnected != true) {
                            openSocket(bluetooth.getRemoteDevice(target))
                        }
                        val output = requireNotNull(socket).outputStream
                        var offset = 0
                        while (offset < bytes.size) {
                            val end = minOf(bytes.size, offset + CHUNK)
                            output.write(bytes, offset, end - offset)
                            offset = end
                        }
                        output.flush()
                        return@withContext
                    } catch (error: IOException) {
                        closeSocket()
                        withContext(Dispatchers.Main) { connectedAddress = null }
                        if (attempt == 1) throw IOException("No se pudo imprimir: ${error.message ?: "conexión perdida"}")
                    }
                }
            }
        }
    }

    /** Prints a receipt image scaled to the paper dots (web printWebBluetoothImage / printThermalImage). */
    suspend fun printBitmap(bitmap: Bitmap, paperWidthMm: Int = paperWidth, address: String? = null) {
        val data = withContext(Dispatchers.Default) {
            val targetWidth = PAPER_DOTS[paperWidthMm] ?: 384
            val targetHeight = maxOf(1, Math.round(bitmap.height * targetWidth.toFloat() / bitmap.width))
            val scaled = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(scaled)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.drawBitmap(
                bitmap,
                null,
                android.graphics.Rect(0, 0, targetWidth, targetHeight),
                Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
            )
            val pixels = IntArray(targetWidth * targetHeight)
            scaled.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight)
            scaled.recycle()
            encodeEscPosRaster(pixels, targetWidth, targetHeight)
        }
        printBytes(data, address)
    }

    suspend fun printText(text: String, address: String? = null) = printBytes(encodeEscPosText(text), address)

    /** Same text as PrinterSettingsSection.testPrint. */
    suspend fun printTest(paperWidthMm: Int = paperWidth, address: String? = null) {
        val columns = paperColumns[paperWidthMm] ?: 32
        printText("PRUEBA DE IMPRESION\n${"-".repeat(columns)}\nPapel $paperWidthMm mm\n", address)
    }

    fun close() {
        stopScan()
        if (receiverRegistered) {
            try { app.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) {}
            receiverRegistered = false
        }
        disconnect()
    }

    private fun loadSaved(): List<SavedPrinter> = try {
        val array = JSONArray(prefs.getString(KEY_SAVED, "[]"))
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            SavedPrinter(item.getString("address"), item.optString("name", "Impresora"), item.optInt("paperWidth", 58))
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun persist() {
        val array = JSONArray()
        savedPrinters.forEach {
            array.put(JSONObject().put("address", it.address).put("name", it.name).put("paperWidth", it.paperWidth))
        }
        prefs.edit().putString(KEY_SAVED, array.toString()).putString(KEY_DEFAULT, defaultAddress).apply()
    }

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
        private const val KEY_SAVED = "saved"
        private const val KEY_DEFAULT = "default"
        private const val KEY_PAPER = "paperWidth"
        private const val CHUNK = 512
    }
}

/**
 * Requests Bluetooth runtime permissions and enabling Bluetooth before running an action
 * (Android 12+: BLUETOOTH_SCAN/CONNECT; Android 11-: location).
 */
class BluetoothGate internal constructor(
    private val manager: PrinterManager,
    private val requestPermissions: (Array<String>) -> Unit,
    private val requestEnable: () -> Unit,
    private val setPending: ((() -> Unit)?) -> Unit,
    private val onError: (String) -> Unit,
) {
    fun run(action: () -> Unit) {
        if (!manager.isBluetoothAvailable) {
            onError("Este dispositivo no dispone de Bluetooth.")
            return
        }
        setPending(action)
        if (!manager.hasPermissions()) requestPermissions(manager.requiredPermissions())
        else if (!manager.isBluetoothEnabled) requestEnable()
        else {
            setPending(null)
            action()
        }
    }
}

@Composable
fun rememberBluetoothGate(manager: PrinterManager, onError: (String) -> Unit): BluetoothGate {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val action = pending
        pending = null
        if (manager.isBluetoothEnabled) action?.invoke() else onError("Activa Bluetooth para usar la impresora.")
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!manager.hasPermissions()) {
            pending = null
            onError("Se necesitan permisos de dispositivos cercanos para buscar y conectar impresoras. Actívalos en los ajustes de Android.")
        } else if (!manager.isBluetoothEnabled) {
            enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else {
            val action = pending
            pending = null
            action?.invoke()
        }
    }
    return remember(manager) {
        BluetoothGate(
            manager,
            requestPermissions = { permissions.launch(it) },
            requestEnable = { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            setPending = { pending = it },
            onError = onError,
        )
    }
}
