package com.byrios.balotaspa.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.byrios.balotaspa.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Versión publicada en `android/version.json` de Firebase Hosting. */
data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val size: Long,
    val mandatory: Boolean,
    val notes: String,
)

sealed interface UpdatePhase {
    data object Available : UpdatePhase
    data class Downloading(val progress: Float?) : UpdatePhase
    data object NeedsPermission : UpdatePhase
    data object ReadyToInstall : UpdatePhase
    data class Failed(val message: String) : UpdatePhase
}

/**
 * Actualizador propio (sin Play Store): consulta [BuildConfig.UPDATE_MANIFEST_URL] al abrir y al volver a la app,
 * descarga la APK verificando tamaño, SHA-256 y paquete, y abre el instalador de Android (el usuario confirma).
 * Solo activo en release ([BuildConfig.UPDATES_ENABLED]); no usa lecturas de Firestore.
 */
class AppUpdater(context: Context) {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val updatesDir = File(this.context.cacheDir, "updates")
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var lastCheckAt = 0L
    private var installPending = false
    private var dismissedVersion by mutableStateOf<Int?>(null)

    var update by mutableStateOf<AppUpdateInfo?>(null)
        private set
    var phase by mutableStateOf<UpdatePhase>(UpdatePhase.Available)
        private set

    val isVisible: Boolean get() = update.let { it != null && (it.mandatory || it.versionCode != dismissedVersion) }

    fun onAppResumed() {
        if (!BuildConfig.UPDATES_ENABLED) return
        if (installPending && phase == UpdatePhase.NeedsPermission && canInstallPackages()) {
            installPending = false
            install()
            return
        }
        val now = System.currentTimeMillis()
        if (checkJob?.isActive == true || downloadJob?.isActive == true || now - lastCheckAt < CHECK_INTERVAL_MS) return
        lastCheckAt = now
        checkJob = scope.launch { check() }
    }

    fun dismiss() {
        val current = update ?: return
        if (current.mandatory || downloadJob?.isActive == true) return
        dismissedVersion = current.versionCode
    }

    /** Descarga (si hace falta) e instala la versión disponible. */
    fun start() {
        val info = update ?: return
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            phase = UpdatePhase.Downloading(null)
            try {
                download(info)
                install()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo descargar la actualización", error)
                phase = UpdatePhase.Failed(
                    (error as? UpdateException)?.message
                        ?: "No se pudo descargar la actualización. Revisa tu conexión e inténtalo de nuevo.",
                )
            }
        }
    }

    fun openInstallPermissionSettings() {
        installPending = true
        phase = UpdatePhase.NeedsPermission
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (error: ActivityNotFoundException) {
            phase = UpdatePhase.Failed("Activa «Instalar apps desconocidas» para BalotasPa en los ajustes del teléfono.")
        }
    }

    fun close() {
        scope.cancel()
    }

    private suspend fun check() {
        try {
            val info = withContext(Dispatchers.IO) { fetchManifest() } ?: return
            if (info.versionCode <= BuildConfig.VERSION_CODE) {
                update = null
                return
            }
            if (update?.versionCode != info.versionCode) phase = UpdatePhase.Available
            update = info
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo consultar la versión publicada", error)
        }
    }

    private fun fetchManifest(): AppUpdateInfo? {
        val manifestUrl = URL(BuildConfig.UPDATE_MANIFEST_URL)
        val connection = (manifestUrl.openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trimStart('\uFEFF')
            val json = JSONObject(text)
            val versionCode = json.optInt("versionCode", 0)
            val apk = json.optString("apk").takeIf { it.isNotBlank() } ?: return null
            val sha256 = json.optString("sha256").lowercase().takeIf { it.matches(SHA256_PATTERN) } ?: return null
            val apkUrl = URL(manifestUrl, apk)
            if (apkUrl.protocol != "https" || versionCode <= 0) return null
            return AppUpdateInfo(
                versionCode = versionCode,
                versionName = json.optString("versionName").ifBlank { versionCode.toString() },
                apkUrl = apkUrl.toString(),
                sha256 = sha256,
                size = json.optLong("size", -1L),
                mandatory = BuildConfig.VERSION_CODE < json.optInt("minVersionCode", 0),
                notes = json.optString("notes").trim(),
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun apkFile(info: AppUpdateInfo) = File(updatesDir, "BalotasPa-${info.versionCode}.apk")

    private suspend fun download(info: AppUpdateInfo): Unit = withContext(Dispatchers.IO) {
        val target = apkFile(info)
        if (target.exists() && sha256Of(target) == info.sha256) return@withContext
        updatesDir.mkdirs()
        updatesDir.listFiles()?.forEach { it.delete() }
        val partial = File(updatesDir, "download-${info.versionCode}.part.apk")
        val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw UpdateException("El servidor de actualizaciones respondió ${connection.responseCode}. Inténtalo más tarde.")
            }
            val total = info.size.takeIf { it > 0 } ?: connection.contentLengthLong.takeIf { it > 0 }
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            var lastPercent = -1
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        read += count
                        val percent = total?.let { (read * 100 / it).toInt().coerceIn(0, 100) }
                        if (percent != null && percent != lastPercent) {
                            lastPercent = percent
                            withContext(Dispatchers.Main) { phase = UpdatePhase.Downloading(percent / 100f) }
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if ((info.size > 0 && read != info.size) || hash != info.sha256) {
                throw UpdateException("La descarga llegó incompleta o dañada. Inténtalo de nuevo.")
            }
            verifyPackage(partial, info)
            if (!partial.renameTo(target)) throw UpdateException("No se pudo guardar la actualización.")
        } finally {
            connection.disconnect()
            if (partial.exists()) partial.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(file: File, info: AppUpdateInfo) {
        val archive = context.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: throw UpdateException("El archivo descargado no es una APK válida.")
        if (archive.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(archive) != info.versionCode.toLong()) {
            throw UpdateException("La actualización publicada no corresponde a esta aplicación.")
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    private fun install() {
        val info = update ?: return
        val file = apkFile(info)
        if (!file.exists()) {
            phase = UpdatePhase.Available
            return
        }
        if (!canInstallPackages()) {
            openInstallPermissionSettings()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            phase = UpdatePhase.ReadyToInstall
        } catch (error: ActivityNotFoundException) {
            phase = UpdatePhase.Failed("Este teléfono no permitió abrir el instalador de Android.")
        }
    }

    private class UpdateException(message: String) : Exception(message)

    private companion object {
        const val TAG = "BalotasPaUpdate"
        const val TIMEOUT_MS = 15_000
        const val CHECK_INTERVAL_MS = 15L * 60 * 1000
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        val SHA256_PATTERN = Regex("^[0-9a-f]{64}$")
    }
}
