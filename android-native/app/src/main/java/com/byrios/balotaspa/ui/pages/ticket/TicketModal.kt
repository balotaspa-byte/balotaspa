package com.byrios.balotaspa.ui.pages.ticket

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.print.rememberBluetoothGate
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.CaptureController
import com.byrios.balotaspa.ui.CircleIconButton
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalPrinter
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Share
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.capturable
import com.byrios.balotaspa.ui.datedDrawName
import com.byrios.balotaspa.ui.noRippleClick
import com.byrios.balotaspa.ui.rememberCaptureController
import com.byrios.balotaspa.ui.webText
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.composables.icons.lucide.R as LR

private val TicketNoticeBg = Color(0xFF111827)
private val TicketAmber100 = Color(0xFFFEF3C7)
private val TicketAmber900 = Color(0xFF78350F)

/** CONTRATO COMPARTIDO: port of src/components/TicketModal.tsx. Do not change this signature. */
@Composable
fun TicketModal(
    ticket: Ticket,
    onClose: () -> Unit,
    saleConfirmation: Boolean = false,
    drawSnapshots: List<Draw>? = null,
    useStoredPrizes: Boolean = false,
) {
    val store = LocalStore.current
    val printer = LocalPrinter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPrinting by remember { mutableStateOf(false) }
    var showThermalPreview by remember { mutableStateOf(false) }
    var printNotice by remember { mutableStateOf<String?>(null) }
    var noticeKey by remember { mutableIntStateOf(0) }
    // Native web path: 58 mm unless the default printer is configured for 80 mm.
    val paperWidth = if (printer.defaultPrinter?.paperWidth == 80) 80 else 58
    val currentDraws = store.draws
    val settings = store.settings
    val draws = remember(currentDraws, drawSnapshots, useStoredPrizes) {
        if (useStoredPrizes) {
            drawSnapshots ?: emptyList()
        } else if (drawSnapshots.isNullOrEmpty()) {
            currentDraws
        } else {
            val snapshotById = drawSnapshots.associateBy { it.id }
            val merged = currentDraws.map { snapshotById[it.id] ?: it }.toMutableList()
            drawSnapshots.forEach { draw -> if (merged.none { it.id == draw.id }) merged.add(draw) }
            merged
        }
    }
    val capture = rememberCaptureController()
    val gate = rememberBluetoothGate(printer) { Dialogs.alert(it) }

    val shortId = ticket.id.take(8)
    val fileName = "ticket-$shortId.png"
    val thermalFileName = "recibo-$shortId.png"
    val singleDrawName = if (ticket.drawIds.size == 1) {
        ticket.drawNames.firstOrNull()?.ifEmpty { null }
            ?: draws.firstOrNull { it.id == ticket.drawIds[0] }?.name?.ifEmpty { null }
            ?: "Sorteo"
    } else {
        ""
    }
    val digitalShareText = if (ticket.drawIds.size == 1) {
        "Ticket para ${ticket.datedDrawName(singleDrawName)}\nTotal de venta: $${formatCurrency(ticket.total)}"
    } else {
        "Ticket ${shortId.uppercase(Locale.ROOT)}\nTotal de venta: $${formatCurrency(ticket.total)}"
    }

    LaunchedEffect(noticeKey) {
        if (printNotice != null) {
            delay(2200)
            printNotice = null
        }
    }

    fun notifyPrint(message: String) {
        printNotice = message
        noticeKey++
    }

    fun handleSave() {
        scope.launch {
            try {
                val bitmap = ticketCaptureBitmap(capture)
                Share.saveToGallery(context, bitmap, fileName)
                Toast.makeText(context, "Imagen guardada en Galería", Toast.LENGTH_SHORT).show()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Dialogs.alert("No se pudo guardar la imagen del ticket.")
            }
        }
    }

    fun handleShare(asPdf: Boolean = false) {
        if (isPrinting) return
        isPrinting = true
        scope.launch {
            try {
                val bitmap = ticketCaptureBitmap(capture)
                if (asPdf) {
                    val file = Share.writePdf(context, listOf(bitmap), "ticket-$shortId.pdf")
                    Share.shareFile(context, file, "application/pdf", "Compartir ticket como PDF")
                } else {
                    ticketShareImage(context, bitmap, fileName, digitalShareText, "Compartir Ticket")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Dialogs.alert("No se pudo compartir el ticket.")
            } finally {
                isPrinting = false
            }
        }
    }

    fun handleShareThermal() {
        isPrinting = true
        scope.launch {
            try {
                val bitmap = withContext(Dispatchers.Default) { createTicketThermalBitmap(ticket, draws, paperWidth) }
                ticketShareImage(context, bitmap, thermalFileName, digitalShareText, "Compartir ticket")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Dialogs.alert("No se pudo compartir el recibo de impresión.")
            } finally {
                isPrinting = false
            }
        }
    }

    fun handlePrint() {
        if (isPrinting) return
        val target = printer.defaultPrinter
        if (target == null) {
            notifyPrint("No hay dispositivo conectado")
            return
        }
        gate.run {
            isPrinting = true
            scope.launch {
                try {
                    val bitmap = withContext(Dispatchers.Default) {
                        createTicketThermalBitmap(ticket, draws, paperWidth, forPrinter = true)
                    }
                    printer.printBitmap(bitmap, paperWidth, target.address)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: IOException) {
                    notifyPrint("No hay dispositivo conectado")
                } catch (error: Exception) {
                    notifyPrint("No se pudo enviar a imprimir")
                } finally {
                    isPrinting = false
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (showThermalPreview) showThermalPreview = false else onClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(
            if (shown) 1f else 0f,
            spring(dampingRatio = 0.9f, stiffness = 250f),
            label = "ticketModal",
        )
        val screenHeight = LocalConfiguration.current.screenHeightDp.dp

        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.80f * progress.coerceIn(0f, 1f)))
                    .systemBarsPadding()
                    .imePadding()
                    .padding(16.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val panelShape = RoundedCornerShape(24.dp)
                Box(
                    Modifier
                        .widthIn(max = 384.dp)
                        .fillMaxWidth()
                        .heightIn(max = screenHeight * 0.94f)
                        .graphicsLayer {
                            alpha = progress.coerceIn(0f, 1f)
                            translationY = (1f - progress) * 50.dp.toPx()
                        }
                        .shadow(24.dp, panelShape)
                        .clip(panelShape)
                        .background(Brand.darkBg)
                        .border(1.dp, Color.White.copy(alpha = 0.10f), panelShape)
                        .noRippleClick { },
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        if (saleConfirmation) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Brand.primary.copy(alpha = 0.10f))
                                    .ticketBottomBorder(Brand.primary.copy(alpha = 0.20f))
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                LIcon(LR.drawable.lucide_ic_circle_check_big, size = 16.dp, tint = Brand.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Venta registrada", style = webText(12.sp, FontWeight.Bold, Color.White))
                            }
                        }

                        Column(
                            Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .background(Color.White)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            if (useStoredPrizes) {
                                Text(
                                    "Ticket histórico: solo se muestran los resultados y premios guardados; los datos no guardados no se pueden verificar.",
                                    style = webText(12.sp, FontWeight.SemiBold, TicketAmber900),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(TicketAmber100)
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            TicketReceiptView(
                                ticket = ticket,
                                draws = draws,
                                settings = settings,
                                useStoredPrizes = useStoredPrizes,
                                modifier = Modifier.capturable(capture),
                            )
                        }

                        Column(
                            Modifier
                                .fillMaxWidth()
                                .ticketTopBorder(Color.White.copy(alpha = 0.05f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TicketActionButton(
                                text = "Compartir Ticket",
                                icon = LR.drawable.lucide_ic_share_2,
                                onClick = { handleShare() },
                                enabled = !isPrinting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .shadow(10.dp, RoundedCornerShape(12.dp), spotColor = Brand.primary.copy(alpha = 0.2f)),
                                height = 40.dp,
                                background = Color.White,
                                contentColor = Tw.violet950,
                                textSize = 12.sp,
                                weight = FontWeight.Black,
                                iconSize = 16.dp,
                                gap = 10.dp,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TicketActionButton(
                                    text = "Imprimir",
                                    icon = LR.drawable.lucide_ic_printer,
                                    onClick = { showThermalPreview = true },
                                    modifier = Modifier.weight(1f),
                                )
                                TicketActionButton(
                                    text = if (isPrinting) "Enviando…" else "Print BT",
                                    icon = LR.drawable.lucide_ic_bluetooth,
                                    onClick = { handlePrint() },
                                    enabled = !isPrinting,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TicketActionButton(
                                    text = "Guardar Foto",
                                    icon = LR.drawable.lucide_ic_download,
                                    onClick = { handleSave() },
                                    modifier = Modifier.weight(1f),
                                )
                                TicketActionButton(
                                    text = "Compartir PDF",
                                    icon = LR.drawable.lucide_ic_file_text,
                                    onClick = { handleShare(asPdf = true) },
                                    enabled = !isPrinting,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                "CERRAR VENTANA",
                                style = webText(10.sp, FontWeight.Bold, Tw.slate500, Tracking.widest),
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .noRippleClick(onClick = onClose)
                                    .padding(vertical = 4.dp),
                            )
                        }
                    }

                    CircleIconButton(
                        LR.drawable.lucide_ic_x,
                        onClose,
                        Modifier.align(Alignment.TopEnd).padding(12.dp),
                    )
                }
            }

            if (showThermalPreview) {
                TicketThermalPreview(
                    ticket = ticket,
                    draws = draws,
                    paperWidth = paperWidth,
                    isPrinting = isPrinting,
                    maxHeight = screenHeight * 0.92f,
                    onClose = { showThermalPreview = false },
                    onShare = { handleShareThermal() },
                    onPrint = { handlePrint() },
                )
            }

            val notice = printNotice
            if (notice != null) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 96.dp)
                        .shadow(16.dp, RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp))
                        .background(TicketNoticeBg)
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LIcon(LR.drawable.lucide_ic_bluetooth, size = 14.dp, tint = Tw.slate300)
                    Spacer(Modifier.width(8.dp))
                    Text(notice, style = webText(11.sp, FontWeight.Bold, Color.White), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun TicketThermalPreview(
    ticket: Ticket,
    draws: List<Draw>,
    paperWidth: Int,
    isPrinting: Boolean,
    maxHeight: Dp,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onPrint: () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "thermalPreview")
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(ticket, draws, paperWidth) {
        image = null
        error = ""
        try {
            image = withContext(Dispatchers.Default) { createTicketThermalBitmap(ticket, draws, paperWidth).asImageBitmap() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message?.ifEmpty { null } ?: "No se pudo preparar la vista del recibo."
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress }
            .background(Color.Black.copy(alpha = 0.85f))
            .noRippleClick(onClick = onClose)
            .systemBarsPadding()
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .graphicsLayer {
                    translationY = (1f - progress) * 18.dp.toPx()
                    val scale = 0.98f + 0.02f * progress
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(24.dp, shape)
                .clip(shape)
                .background(Brand.darkBg)
                .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                .noRippleClick { },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .ticketBottomBorder(Color.White.copy(alpha = 0.10f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LIcon(LR.drawable.lucide_ic_printer, size = 16.dp, tint = Brand.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    "$paperWidth mm · Monocromo",
                    style = webText(9.sp, FontWeight.Bold, Tw.slate400),
                    modifier = Modifier.weight(1f),
                )
                WebClickable(
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).padding(6.dp),
                    pressedScale = 1f,
                    onClick = onClose,
                ) {
                    LIcon(LR.drawable.lucide_ic_x, size = 16.dp, tint = Tw.slate300)
                }
            }

            Box(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .background(Tw.slate200)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                val current = image
                when {
                    error.isNotEmpty() -> Text(
                        error,
                        style = webText(12.sp, FontWeight.Bold, ReceiptColors.rose700),
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(12.dp),
                    )
                    current == null -> Text(
                        "Preparando imagen…",
                        style = webText(12.sp, FontWeight.Bold, Tw.slate600),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(12.dp),
                    )
                    else -> Image(
                        current,
                        contentDescription = "Recibo de venta",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(10.dp)
                            .background(Color.White),
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .ticketTopBorder(Color.White.copy(alpha = 0.10f))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TicketActionButton(
                    text = "Compartir Recibo",
                    icon = LR.drawable.lucide_ic_share_2,
                    onClick = onShare,
                    enabled = !isPrinting,
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                    background = Color.White.copy(alpha = 0.10f),
                    contentColor = Color.White,
                    weight = FontWeight.Black,
                )
                TicketActionButton(
                    text = if (isPrinting) "Enviando…" else "Print BT",
                    icon = LR.drawable.lucide_ic_printer,
                    onClick = onPrint,
                    enabled = !isPrinting,
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                    background = Color.White,
                    contentColor = Tw.violet950,
                    weight = FontWeight.Black,
                )
            }
        }
    }
}

@Composable
private fun TicketActionButton(
    text: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabledAlpha: Float = 0.5f,
    height: Dp = 31.dp,
    background: Color = Color.White.copy(alpha = 0.05f),
    contentColor: Color = Tw.slate300,
    textSize: TextUnit = 10.sp,
    weight: FontWeight = FontWeight.Bold,
    iconSize: Dp = 14.dp,
    gap: Dp = 8.dp,
) {
    val shape = RoundedCornerShape(12.dp)
    WebClickable(
        modifier = modifier
            .height(height)
            .graphicsLayer { alpha = if (enabled) 1f else disabledAlpha }
            .clip(shape)
            .background(background, shape),
        enabled = enabled,
        onClick = onClick,
    ) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            LIcon(icon, size = iconSize, tint = contentColor)
            Spacer(Modifier.width(gap))
            Text(text.uppercase(), style = webText(textSize, weight, contentColor, Tracking.widest), maxLines = 1)
        }
    }
}

private fun Modifier.ticketTopBorder(color: Color): Modifier = this.drawBehind {
    val stroke = 1.dp.toPx()
    drawLine(color, Offset(0f, stroke / 2), Offset(size.width, stroke / 2), stroke)
}

private fun Modifier.ticketBottomBorder(color: Color): Modifier = this.drawBehind {
    val stroke = 1.dp.toPx()
    drawLine(color, Offset(0f, size.height - stroke / 2), Offset(size.width, size.height - stroke / 2), stroke)
}

/** Captured receipt as a software ARGB bitmap (hardware bitmaps cannot be encoded on every device). */
private suspend fun ticketCaptureBitmap(capture: CaptureController): Bitmap {
    val captured = capture.capture()
    return if (captured.config == Bitmap.Config.ARGB_8888) captured else captured.copy(Bitmap.Config.ARGB_8888, false)
}

/** Shares a PNG together with the web share text (Capacitor Share: title + text + url). */
private suspend fun ticketShareImage(context: Context, bitmap: Bitmap, fileName: String, text: String, dialogTitle: String) {
    val file = Share.writePng(context, bitmap, fileName)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, "Ticket de Lotería")
        clipData = ClipData.newRawUri(fileName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, dialogTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
