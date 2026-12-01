package com.byrios.balotaspa.ui.pages.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.print.PrinterManager
import com.byrios.balotaspa.print.THERMAL_PAPER_WIDTHS
import com.byrios.balotaspa.print.rememberBluetoothGate
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalPrinter
import com.byrios.balotaspa.ui.SelectOption
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.WebSelect
import com.byrios.balotaspa.ui.dashedBorder
import com.byrios.balotaspa.ui.webText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

private data class PrinterMessage(val error: Boolean, val text: String)

private val PRINTER_WIDTH_OPTIONS = THERMAL_PAPER_WIDTHS.map { SelectOption(it.toString(), "$it mm") }

/** Port of PrinterSettingsSection.tsx (native Bluetooth ESC/POS mode). */
@Composable
internal fun SettingsPrinterSection() {
    val printer = LocalPrinter.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<PrinterMessage?>(null) }
    var paperWidth by remember { mutableIntStateOf(printer.paperWidth) }
    var connectedPrinter by remember { mutableStateOf<PrinterManager.SavedPrinter?>(null) }
    val gate = rememberBluetoothGate(printer) { text -> message = PrinterMessage(true, text) }
    val defaultPrinter = printer.defaultPrinter
    val busy = printer.busyAddress

    DisposableEffect(printer) { onDispose { printer.stopScan() } }

    fun startScan() {
        message = null
        gate.run {
            val error = printer.startScan()
            if (error != null) message = PrinterMessage(true, error)
        }
    }

    fun connect(address: String, width: Int?, successText: (String) -> String, fallbackError: String) {
        message = null
        gate.run {
            scope.launch {
                try {
                    val saved = printer.connect(address, width)
                    paperWidth = saved.paperWidth
                    message = PrinterMessage(false, successText(saved.name))
                    connectedPrinter = saved
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = PrinterMessage(true, e.message ?: fallbackError)
                }
            }
        }
    }

    fun selectWidth(width: Int) {
        paperWidth = width
        try {
            printer.paperWidth = width
        } catch (e: Exception) {
            message = PrinterMessage(true, e.message ?: "No se pudo guardar el ancho de papel.")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "IMPRESORAS",
                style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.widest),
                modifier = Modifier.weight(1f),
            )
            WebClickable(
                Modifier
                    .height(36.dp)
                    .alpha(if (printer.scanning) 0.5f else 1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White),
                enabled = !printer.scanning,
                onClick = { startScan() },
            ) {
                Row(
                    Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (printer.scanning) {
                        SettingsSpinner(15.dp, Tw.violet950)
                    } else {
                        LIcon(LR.drawable.lucide_ic_refresh_cw, size = 15.dp, tint = Tw.violet950)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (printer.scanning) "BUSCANDO" else "BUSCAR",
                        style = webText(TwSize.x10, FontWeight.Black, Tw.violet950, Tracking.wider),
                    )
                }
            }
        }

        if (defaultPrinter != null) {
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Tw.emerald500.copy(alpha = 0.05f))
                    .border(1.dp, Tw.emerald500.copy(alpha = 0.20f), shape)
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Tw.emerald500.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center,
                    ) { LIcon(LR.drawable.lucide_ic_printer, size = 18.dp, tint = Tw.emerald400) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            defaultPrinter.name,
                            style = webText(TwSize.sm, FontWeight.Bold, Color.White),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "BLUETOOTH · ESC/POS · Predeterminada",
                            style = webText(TwSize.x10, FontWeight.Bold, Tw.slate400),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ANCHO DE PAPEL",
                        style = webText(TwSize.x10, FontWeight.Black, Tw.slate300, Tracking.widest),
                        modifier = Modifier.weight(1f),
                    )
                    PrinterWidthSelect(paperWidth) { selectWidth(it) }
                }
            }
        }

        if (printer.scanning) {
            Text(
                "Buscando impresoras Bluetooth cercanas…",
                style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400),
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        printer.found.toList().forEach { device ->
            val name = device.name?.takeIf { it.isNotBlank() } ?: "Impresora"
            PrinterRow(
                title = name,
                subtitle = "BLUETOOTH · ESC/POS · ${device.address}",
                subtitleColor = Tw.slate500,
                subtitleWeight = FontWeight.Normal,
            ) {
                PrinterSmallButton(
                    text = "Conectar",
                    loading = busy == device.address,
                    icon = LR.drawable.lucide_ic_check,
                    enabled = busy == null,
                    height = 32,
                ) {
                    connect(
                        device.address,
                        null,
                        { "$it se conectó y quedó guardada como predeterminada." },
                        "No se pudo conectar con la impresora.",
                    )
                }
            }
        }

        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "DISPOSITIVOS GUARDADOS",
                style = webText(TwSize.x10, FontWeight.Black, Tw.slate400, Tracking.widest),
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            val saved = printer.savedPrinters
            if (saved.isNotEmpty()) {
                saved.forEach { profile ->
                    PrinterRow(
                        title = profile.name,
                        subtitle = "BLUETOOTH · ESC/POS",
                        subtitleColor = Tw.slate500,
                        subtitleWeight = FontWeight.Normal,
                    ) {
                        if (defaultPrinter?.address != profile.address) {
                            PrinterSmallButton(
                                text = "Conectar",
                                loading = busy == profile.address,
                                icon = null,
                                enabled = busy == null,
                                height = 32,
                            ) {
                                connect(
                                    profile.address,
                                    profile.paperWidth,
                                    { "$it es la impresora predeterminada." },
                                    "No se pudo seleccionar la impresora.",
                                )
                            }
                        }
                        WebClickable(
                            Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp),
                            onClick = {
                                try {
                                    printer.forget(profile.address)
                                    message = PrinterMessage(false, "${profile.name} se quitó de los dispositivos guardados.")
                                } catch (e: Exception) {
                                    message = PrinterMessage(true, e.message ?: "No se pudo quitar la impresora.")
                                }
                            },
                        ) { LIcon(LR.drawable.lucide_ic_trash_2, size = 15.dp, tint = Tw.slate500) }
                    }
                }
            } else {
                Text(
                    "No hay dispositivos guardados.",
                    style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .dashedBorder(Color.White.copy(alpha = 0.10f), 12.dp, 1.dp, 4.dp)
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                )
            }
        }

        message?.let { msg ->
            val shape = RoundedCornerShape(12.dp)
            val color = if (msg.error) Tw.rose300 else SettingsLime300
            val accent = if (msg.error) Tw.rose400 else SettingsLime400
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(accent.copy(alpha = 0.10f))
                    .border(1.dp, accent.copy(alpha = 0.20f), shape)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LIcon(LR.drawable.lucide_ic_circle_alert, size = 15.dp, tint = color)
                Spacer(Modifier.width(8.dp))
                Text(msg.text, style = webText(TwSize.xs, FontWeight.Bold, color))
            }
        }
    }

    connectedPrinter?.let { saved ->
        PrinterConnectedModal(
            printer = printer,
            saved = saved,
            paperWidth = paperWidth,
            scope = scope,
            onWidth = { selectWidth(it) },
            onClose = { connectedPrinter = null },
        )
    }
}

@Composable
private fun PrinterWidthSelect(value: Int, onChange: (Int) -> Unit) {
    WebSelect(
        value = value.toString(),
        options = PRINTER_WIDTH_OPTIONS,
        onSelect = { onChange(it.toInt()) },
        modifier = Modifier.widthIn(min = 104.dp).height(36.dp),
        textStyle = webText(TwSize.xs, FontWeight.Black, Color.White),
        background = Color.Black.copy(alpha = 0.20f),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
    )
}

@Composable
private fun PrinterRow(
    title: String,
    subtitle: String,
    subtitleColor: Color,
    subtitleWeight: FontWeight,
    actions: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LIcon(LR.drawable.lucide_ic_bluetooth, size = 17.dp, tint = Tw.slate400)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = webText(TwSize.sm, FontWeight.Bold, Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = webText(TwSize.x10, subtitleWeight, subtitleColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        actions()
    }
}

@Composable
private fun PrinterSmallButton(
    text: String,
    loading: Boolean,
    icon: Int?,
    enabled: Boolean,
    height: Int,
    onClick: () -> Unit,
) {
    WebClickable(
        Modifier
            .height(height.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.10f)),
        enabled = enabled,
        onClick = onClick,
    ) {
        Row(
            Modifier.align(Alignment.Center).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                SettingsSpinner(13.dp, Color.White)
                Spacer(Modifier.width(6.dp))
            } else if (icon != null) {
                LIcon(icon, size = 13.dp, tint = Color.White)
                Spacer(Modifier.width(6.dp))
            }
            Text(text.uppercase(), style = webText(TwSize.x9, FontWeight.Black, Color.White, Tracking.wider))
        }
    }
}

/** Extra native step: choose the paper width and print a test page right after connecting. */
@Composable
private fun PrinterConnectedModal(
    printer: PrinterManager,
    saved: PrinterManager.SavedPrinter,
    paperWidth: Int,
    scope: CoroutineScope,
    onWidth: (Int) -> Unit,
    onClose: () -> Unit,
) {
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<PrinterMessage?>(null) }

    WebModal(onDismiss = onClose, bottom = false, maxWidth = 368.dp, panelColor = SettingsModalBg) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Tw.emerald500.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) { LIcon(LR.drawable.lucide_ic_printer, size = 20.dp, tint = Tw.emerald400) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "IMPRESORA CONECTADA",
                        style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.wider),
                    )
                    Text(
                        saved.name,
                        style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ANCHO DE PAPEL", style = webText(TwSize.x10, FontWeight.Black, Tw.slate300, Tracking.widest))
                THERMAL_PAPER_WIDTHS.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { width ->
                            val selected = width == paperWidth
                            WebButton(
                                text = "$width mm",
                                onClick = {
                                    onWidth(width)
                                    result = null
                                },
                                modifier = Modifier.weight(1f),
                                height = 40.dp,
                                shape = RoundedCornerShape(12.dp),
                                background = if (selected) Color.White else Color.Black.copy(alpha = 0.20f),
                                contentColor = if (selected) Tw.violet950 else Tw.slate300,
                                textSize = TwSize.xs,
                                border = if (selected) Color.Transparent else Color.White.copy(alpha = 0.10f),
                                tracking = Tracking.wider,
                                uppercase = false,
                            )
                        }
                    }
                }
            }

            WebButton(
                text = if (testing) "Imprimiendo..." else "Imprimir prueba",
                onClick = {
                    testing = true
                    result = null
                    scope.launch {
                        try {
                            printer.printTest(paperWidth, saved.address)
                            result = PrinterMessage(false, "Prueba enviada a ${saved.name}.")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            result = PrinterMessage(true, e.message ?: "No se pudo imprimir la prueba.")
                        } finally {
                            testing = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !testing,
                height = 44.dp,
                shape = RoundedCornerShape(16.dp),
                background = Brand.primary.copy(alpha = 0.10f),
                contentColor = Color.White,
                textSize = TwSize.xs,
                icon = LR.drawable.lucide_ic_printer,
                border = Brand.primary.copy(alpha = 0.20f),
                tracking = Tracking.wider,
                iconSize = 16.dp,
            )

            result?.let { msg ->
                Text(
                    msg.text,
                    style = webText(TwSize.xs, FontWeight.Bold, if (msg.error) Tw.rose300 else SettingsLime300),
                )
            }

            WebButton(
                text = "Listo",
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
                height = 44.dp,
                shape = RoundedCornerShape(16.dp),
                background = Color.White,
                contentColor = Tw.violet950,
            )
        }
    }
}
