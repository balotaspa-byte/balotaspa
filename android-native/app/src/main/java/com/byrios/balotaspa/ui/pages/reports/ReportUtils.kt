package com.byrios.balotaspa.ui.pages.reports

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.jsToFixed
import com.byrios.balotaspa.ui.CaptureController
import com.byrios.balotaspa.ui.capturable
import java.io.File
import java.io.FileOutputStream
import java.text.Collator
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Colors used by the report screens that are not part of the shared Tw palette. */
internal object RptColor {
    val red600 = Color(0xFFDC2626)
    val red700 = Color(0xFFB91C1C)
    val red800 = Color(0xFF991B1B)
    val red900 = Color(0xFF7F1D1D)
    val red50 = Color(0xFFFEF2F2)
    val red100 = Color(0xFFFEE2E2)
    val green300 = Color(0xFF86EFAC)
    val green600 = Color(0xFF16A34A)
    val green700 = Color(0xFF15803D)
    val green950 = Color(0xFF052E16)
    val emerald50 = Color(0xFFECFDF5)
    val emerald100 = Color(0xFFD1FAE5)
    val emerald600 = Color(0xFF059669)
    val emerald700 = Color(0xFF047857)
    val emerald800 = Color(0xFF065F46)
    val yellow300 = Color(0xFFFDE047)
    val yellow500 = Color(0xFFEAB308)
    val slate50 = Color(0xFFF8FAFC)
    val slate100 = Color(0xFFF1F5F9)
    val gray50 = Color(0xFFF9FAFB)
    val gray100 = Color(0xFFF3F4F6)
    val gray200 = Color(0xFFE5E7EB)
    val gray300 = Color(0xFFD1D5DB)
    val gray400 = Color(0xFF9CA3AF)
    val gray500 = Color(0xFF6B7280)
    val gray600 = Color(0xFF4B5563)
    val gray700 = Color(0xFF374151)
    val gray800 = Color(0xFF1F2937)
    val gray900 = Color(0xFF111827)
    val blue50 = Color(0xFFEFF6FF)
    val blue600 = Color(0xFF2563EB)
    val blue700 = Color(0xFF1D4ED8)
    val orange600 = Color(0xFFEA580C)
    val purple50 = Color(0xFFFAF5FF)
    val purple600 = Color(0xFF9333EA)
    val purple700 = Color(0xFF7E22CE)
    val violet900 = Color(0xFF4C1D95)
    val indigo600 = Color(0xFF4F46E5)
    val winnerCard = Color(0xFF0E1B14)
}

/** `$${formatCurrency(Math.abs(value))}` with a leading "-" for negatives. */
internal fun reportSignedMoney(value: Double): String =
    "${if (value < 0) "-" else ""}$${formatCurrency(kotlin.math.abs(value))}"

/** `Number.isInteger(x) ? x : x.toFixed(2)` used for piece counts. */
internal fun reportPieces(value: Double): String =
    if (value == Math.rint(value) && value.isFinite()) value.toLong().toString() else jsToFixed(value, 2)

/** `name.replace(/[^a-z0-9]+/gi, '-')` style sanitizing for file names. */
internal fun reportSafeName(value: String): String =
    value.replace(Regex("[^A-Za-z0-9]+"), "-")

/** `localeCompare(…, 'es', { sensitivity: 'base' })`. */
internal val reportNameCollator: Collator = Collator.getInstance(Locale.forLanguageTag("es")).apply {
    strength = Collator.PRIMARY
}

/** Default `localeCompare` (no locale/options). */
internal val reportDefaultCollator: Collator = Collator.getInstance(Locale.getDefault())

/** `new Date().toLocaleDateString()` (device locale, numeric). */
internal fun reportLocaleDate(date: LocalDate = LocalDate.now()): String {
    val locale = Locale.getDefault()
    return if (locale.country.equals("US", ignoreCase = true)) {
        "${date.monthValue}/${date.dayOfMonth}/${date.year}"
    } else {
        "${date.dayOfMonth}/${date.monthValue}/${date.year}"
    }
}

private val REPORT_ES_MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic")

/** `toLocaleDateString('es-ES', { day: '2-digit', month: 'short', year: 'numeric' })` -> "05 ene 2025". */
internal fun reportEsShortDate(date: LocalDate): String =
    "${date.dayOfMonth.toString().padStart(2, '0')} ${REPORT_ES_MONTHS[date.monthValue - 1]} ${date.year}"

/**
 * Mimics JavaScript object key enumeration order: integer-like keys (canonical array indices) first in
 * ascending numeric order, then the rest in insertion order.
 */
internal fun <V> reportJsKeyOrder(map: Map<String, V>): List<Map.Entry<String, V>> {
    fun isIndex(key: String): Boolean =
        key.isNotEmpty() && key.all { it in '0'..'9' } && (key == "0" || !key.startsWith("0")) && key.length < 10
    val (indices, others) = map.entries.partition { isIndex(it.key) }
    return indices.sortedBy { it.key.toLong() } + others
}

private fun reportSharedDir(context: Context): File = File(context.cacheDir, "shared").apply { mkdirs() }

internal suspend fun reportWriteBytes(context: Context, bytes: ByteArray, fileName: String): File =
    withContext(Dispatchers.IO) {
        val file = File(reportSharedDir(context), fileName)
        FileOutputStream(file).use { it.write(bytes) }
        file
    }

internal suspend fun reportWritePng(context: Context, bitmap: Bitmap, fileName: String): File =
    withContext(Dispatchers.IO) {
        val file = File(reportSharedDir(context), fileName)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        file
    }

/** Capacitor `Share.share({ title, text, url, dialogTitle })` equivalent. */
internal fun reportShareFile(
    context: Context,
    file: File,
    mime: String,
    title: String,
    text: String,
    dialogTitle: String,
) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TITLE, title)
        if (text.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, text)
        clipData = ClipData.newRawUri(title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, dialogTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** `shareGeneratedImage({ dataUrl, fileName, title, text, dialogTitle })`. */
internal suspend fun reportShareBitmap(
    context: Context,
    bitmap: Bitmap,
    fileName: String,
    title: String,
    text: String,
    dialogTitle: String = "Compartir imagen",
) {
    val file = reportWritePng(context, bitmap, fileName)
    reportShareFile(context, file, "image/png", title, text, dialogTitle)
}

/**
 * Renders [content] off-screen (not drawn) at a fixed [width] so it can be captured with [controller]
 * (web: hidden `position: fixed; left: -9999px` receipt captured with html-to-image).
 */
@Composable
internal fun ReportHiddenCapture(
    controller: CaptureController,
    width: Dp,
    content: @Composable () -> Unit,
) {
    Box(Modifier.size(0.dp)) {
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredWidth(width)
                .capturable(controller, visible = false),
        ) { content() }
    }
}

/** `animate-spin rounded-full border-b-2` spinner. */
@Composable
internal fun ReportSpinner(size: Dp, color: Color, strokeWidth: Dp = 2.dp, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "reportSpin")
    val angle by transition.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(1000, easing = LinearEasing)),
        label = "reportSpinAngle",
    )
    Canvas(modifier.size(size).rotate(angle)) {
        val stroke = strokeWidth.toPx()
        drawArc(
            color = color,
            startAngle = 45f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
            size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Butt),
        )
    }
}
