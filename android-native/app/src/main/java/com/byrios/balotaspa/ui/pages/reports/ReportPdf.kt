package com.byrios.balotaspa.ui.pages.reports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.byrios.balotaspa.core.formatCurrency
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.Normalizer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Port of src/utils/shareReportPdf.ts (pdf-lib / canvas drawing) using android PdfDocument and Canvas. */

internal data class ReportRow(val label: String, val detail: String)

internal data class BestSellingReportData(
    val drawName: String,
    val drawTime: String,
    val date: String,
    val totalSold: String,
    val category: String? = null,
    val isExcess: Boolean = false,
    val chances: List<ReportRow>,
    val combinations: List<ReportRow>,
    val chancesGrid: Map<String, Double>? = null,
    /** Aclaración junto al filtro: de quién son las ventas y si se quitó el excedente. */
    val scopeNote: String? = null,
)

internal data class SettlementDrawSummary(
    val drawId: String,
    val drawName: String,
    val drawTime: String,
    val sales: Double,
    val prizes: Double,
    val commission: Double,
    val utility: Double,
)

internal data class SettlementReportTotals(
    val sales: Double,
    val prizes: Double,
    val commission: Double,
    val utility: Double,
)

internal data class SettlementPdfData(
    val operatorName: String,
    val date: String,
    val totals: SettlementReportTotals,
    val draws: List<SettlementDrawSummary>,
)

private const val PDF_PAGE_WIDTH = 595.28f
private const val PDF_PAGE_HEIGHT = 841.89f
private const val PDF_MARGIN = 36f
private const val PDF_CONTENT_WIDTH = PDF_PAGE_WIDTH - PDF_MARGIN * 2

private val pdfRegular: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
private val pdfBold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

private fun pdfRgb(r: Double, g: Double, b: Double): Int =
    android.graphics.Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())

private fun pdfPaint(font: Typeface, size: Float, color: Int = android.graphics.Color.BLACK): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font
        textSize = size
        this.color = color
    }

private fun pdfWidth(text: String, font: Typeface, size: Float): Float = pdfPaint(font, size).measureText(text)

private fun pdfSafeText(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^\\x20-\\x7E]"), " ")

/** Truncates with "..." until it fits (web loop never shrinks the text; this keeps the intent). */
private fun pdfFitText(text: String, font: Typeface, size: Float, maxWidth: Float): String {
    val safe = pdfSafeText(text)
    if (safe.length <= 1 || pdfWidth(safe, font, size) <= maxWidth) return safe
    var base = safe
    while (base.isNotEmpty()) {
        base = base.dropLast(1)
        val candidate = "$base..."
        if (pdfWidth(candidate, font, size) <= maxWidth) return candidate
    }
    return "..."
}

/** pdf-lib style page: bottom-left origin coordinates recorded as draw operations. */
private class PdfPageOps {
    val ops = mutableListOf<(Canvas) -> Unit>()

    fun text(text: String, x: Float, y: Float, size: Float, font: Typeface, color: Int) {
        ops += { canvas -> canvas.drawText(text, x, PDF_PAGE_HEIGHT - y, pdfPaint(font, size, color)) }
    }

    fun rect(x: Float, y: Float, width: Float, height: Float, color: Int, borderWidth: Float = 0f, borderColor: Int = 0) {
        ops += { canvas ->
            val top = PDF_PAGE_HEIGHT - y - height
            canvas.drawRect(x, top, x + width, top + height, Paint().apply { this.color = color; style = Paint.Style.FILL })
            if (borderWidth > 0f) {
                canvas.drawRect(
                    x, top, x + width, top + height,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = borderColor
                        style = Paint.Style.STROKE
                        strokeWidth = borderWidth
                    },
                )
            }
        }
    }
}

private val PDF_FOOTER_COLOR = pdfRgb(0.42, 0.46, 0.52)

private suspend fun pdfRender(pages: List<PdfPageOps>): ByteArray = withContext(Dispatchers.Default) {
    val document = PdfDocument()
    try {
        pages.forEachIndexed { index, ops ->
            val info = PdfDocument.PageInfo.Builder(
                Math.round(PDF_PAGE_WIDTH), Math.round(PDF_PAGE_HEIGHT), index + 1,
            ).create()
            val page = document.startPage(info)
            val canvas = page.canvas
            ops.ops.forEach { it(canvas) }
            val label = "Pagina ${index + 1} de ${pages.size}"
            canvas.drawText(
                label,
                PDF_PAGE_WIDTH - PDF_MARGIN - pdfWidth(label, pdfRegular, 8f),
                PDF_PAGE_HEIGHT - 18f,
                pdfPaint(pdfRegular, 8f, PDF_FOOTER_COLOR),
            )
            document.finishPage(page)
        }
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        out.toByteArray()
    } finally {
        document.close()
    }
}

private val PDF_DARK = pdfRgb(0.08, 0.12, 0.18)

private fun PdfPageOps.centered(text: String, y: Float, size: Float, font: Typeface) {
    val safe = pdfSafeText(text)
    val width = pdfWidth(safe, font, size)
    text(safe, (PDF_PAGE_WIDTH - width) / 2, y, size, font, PDF_DARK)
}

internal suspend fun createSettlementPdf(context: Context, data: SettlementPdfData, fileName: String): File {
    val muted = pdfRgb(0.40, 0.45, 0.52)
    val pages = mutableListOf(PdfPageOps())
    var page = pages.last()
    var y = PDF_PAGE_HEIGHT - PDF_MARGIN

    page.centered("LIQUIDACION FINAL", y, 17f, pdfBold)
    y -= 24
    page.centered("Fecha: ${data.date}", y, 10f, pdfRegular)
    y -= 16
    page.centered("Operador: ${pdfFitText(data.operatorName, pdfRegular, 10f, PDF_CONTENT_WIDTH - 80)}", y, 10f, pdfRegular)
    y -= 28

    val summaryRows = listOf(
        "Ventas brutas" to data.totals.sales,
        "Premios" to data.totals.prizes,
        "Comision" to data.totals.commission,
        "Utilidad" to data.totals.utility,
    )
    val summaryWidth = (PDF_CONTENT_WIDTH - 9) / 2
    val summaryHeight = 43f
    summaryRows.forEachIndexed { index, (label, value) ->
        val column = index % 2
        val row = index / 2
        val x = PDF_MARGIN + column * (summaryWidth + 9)
        val boxY = y - (row + 1) * (summaryHeight + 7)
        val isUtility = label == "Utilidad"
        page.rect(
            x, boxY, summaryWidth, summaryHeight,
            if (isUtility) pdfRgb(0.90, 0.96, 0.92) else pdfRgb(0.96, 0.97, 0.98),
            0.5f, pdfRgb(0.85, 0.88, 0.90),
        )
        page.text(label.uppercase(), x + 10, boxY + 26, 8f, pdfBold, muted)
        page.text(
            reportSignedMoney(value), x + 10, boxY + 9, 13f, pdfBold,
            if (isUtility) pdfRgb(0.05, 0.42, 0.28) else PDF_DARK,
        )
    }
    y -= summaryHeight * 2 + 42

    page.text("RESUMEN POR SORTEO", PDF_MARGIN, y, 10f, pdfBold, PDF_DARK)
    y -= 18
    val widths = listOf(165f, 90f, 90f, 90f, PDF_CONTENT_WIDTH - 435)
    val headers = listOf("SORTEO", "VENTAS", "PREMIOS", "COMISION", "UTILIDAD")
    val rowHeight = 31f
    fun drawTableHeader() {
        var x = PDF_MARGIN
        page.rect(PDF_MARGIN, y - rowHeight + 3, PDF_CONTENT_WIDTH, rowHeight, PDF_DARK)
        headers.forEachIndexed { index, header ->
            page.text(header, x + 5, y - 16, 7f, pdfBold, android.graphics.Color.WHITE)
            x += widths[index]
        }
        y -= rowHeight
    }
    drawTableHeader()

    if (data.draws.isEmpty()) {
        page.text("No hay ventas por sorteo para esta fecha.", PDF_MARGIN, y - 12, 9f, pdfRegular, muted)
    } else {
        data.draws.forEach { draw ->
            if (y - rowHeight < PDF_MARGIN + 22) {
                pages += PdfPageOps()
                page = pages.last()
                y = PDF_PAGE_HEIGHT - PDF_MARGIN
                page.text("LIQUIDACION FINAL - CONTINUACION", PDF_MARGIN, y, 9f, pdfBold, PDF_DARK)
                y -= 18
                drawTableHeader()
            }
            val values = listOf(
                "${draw.drawName}${if (draw.drawTime.isNotEmpty()) " - ${draw.drawTime}" else ""}",
                "$${formatCurrency(draw.sales)}",
                "$${formatCurrency(draw.prizes)}",
                "$${formatCurrency(draw.commission)}",
                reportSignedMoney(draw.utility),
            )
            var x = PDF_MARGIN
            values.forEachIndexed { valueIndex, value ->
                val font = if (valueIndex == 0) pdfBold else pdfRegular
                page.text(pdfFitText(value, font, 7.5f, widths[valueIndex] - 10), x + 5, y - 16, 7.5f, font, PDF_DARK)
                x += widths[valueIndex]
            }
            y -= rowHeight
        }
    }

    return reportWriteBytes(context, pdfRender(pages), fileName)
}

internal suspend fun createBestSellingPdf(context: Context, data: BestSellingReportData, fileName: String): File {
    val rowHeight = 18f
    val pages = mutableListOf(PdfPageOps())
    var page = pages.last()
    var y = PDF_PAGE_HEIGHT - PDF_MARGIN

    fun ensureSpace(needed: Float) {
        if (y - needed >= PDF_MARGIN) return
        pages += PdfPageOps()
        page = pages.last()
        y = PDF_PAGE_HEIGHT - PDF_MARGIN
    }

    fun drawSection(title: String, rows: List<ReportRow>) {
        if (rows.isEmpty()) return
        ensureSpace(rowHeight * 3)
        page.text(pdfSafeText(title), PDF_MARGIN, y, 12f, pdfBold, PDF_DARK)
        y -= rowHeight
        rows.forEachIndexed { index, row ->
            ensureSpace(rowHeight)
            if (index % 2 == 0) {
                page.rect(PDF_MARGIN, y - 5, PDF_CONTENT_WIDTH, rowHeight, pdfRgb(0.94, 0.96, 0.95))
            }
            page.text("${index + 1}.", PDF_MARGIN + 6, y, 10f, pdfRegular, pdfRgb(0.42, 0.46, 0.52))
            page.text(pdfFitText(row.label, pdfBold, 11f, PDF_CONTENT_WIDTH * 0.5f), PDF_MARGIN + 36, y, 11f, pdfBold, PDF_DARK)
            val detail = pdfFitText(row.detail, pdfRegular, 11f, PDF_CONTENT_WIDTH * 0.4f)
            page.text(
                detail, PDF_PAGE_WIDTH - PDF_MARGIN - 6 - pdfWidth(detail, pdfRegular, 11f), y, 11f, pdfRegular, PDF_DARK,
            )
            y -= rowHeight
        }
        y -= rowHeight / 2
    }

    page.centered("Mas vendidos - ${data.drawName}", y, 16f, pdfBold)
    y -= 20
    page.centered("${data.drawTime} - ${data.date}", y, 10f, pdfRegular)
    y -= 22
    if (!data.category.isNullOrEmpty()) {
        page.centered("Filtro: ${data.category}", y, 9f, pdfRegular)
        y -= 18
    }
    if (!data.scopeNote.isNullOrEmpty()) {
        page.centered(pdfFitText(data.scopeNote, pdfRegular, 9f, PDF_CONTENT_WIDTH), y, 9f, pdfRegular)
        y -= 18
    }

    val boxHeight = 62f
    page.rect(PDF_MARGIN, y - boxHeight, PDF_CONTENT_WIDTH, boxHeight, pdfRgb(0.09, 0.55, 0.29))
    val labelText = if (data.isExcess) "TOTAL EXCEDENTE" else "TOTAL VENDIDO"
    page.text(labelText, (PDF_PAGE_WIDTH - pdfWidth(labelText, pdfBold, 10f)) / 2, y - 20, 10f, pdfBold, pdfRgb(0.85, 1.0, 0.9))
    val totalText = pdfSafeText(data.totalSold)
    page.text(totalText, (PDF_PAGE_WIDTH - pdfWidth(totalText, pdfBold, 28f)) / 2, y - 50, 28f, pdfBold, android.graphics.Color.WHITE)
    y -= boxHeight + 26
    drawSection(if (data.isExcess) "Excedentes (piezas)" else "Chances (piezas)", data.chances)
    drawSection("Combinaciones (monto)", data.combinations)

    return reportWriteBytes(context, pdfRender(pages), fileName)
}

private fun imgColor(hex: String): Int = android.graphics.Color.parseColor(hex)

private fun imgPaint(bold: Boolean, size: Float, color: String, align: Paint.Align): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (bold) pdfBold else pdfRegular
        textSize = size
        this.color = imgColor(color)
        textAlign = align
    }

/** Port of createBestSellingImage (canvas 1800px wide at scale 2). */
internal suspend fun createBestSellingImage(data: BestSellingReportData): Bitmap = withContext(Dispatchers.Default) {
    val scale = 2f
    val width = 1800f
    val margin = 64f
    val comboColumns = 6
    val comboRowHeight = 58f
    val sales = data.chancesGrid ?: emptyMap()
    val hasChanceGrid = sales.values.any { it > 0 }
    val gridHeight = if (hasChanceGrid) 10 * 78f + 9 * 8f else 0f
    val comboRows = ceil(data.combinations.size / comboColumns.toDouble()).toInt()
    // La nota baja el resto del contenido para no tapar el recuadro del total.
    val noteShift = if (data.scopeNote.isNullOrEmpty()) 0f else 26f
    val height = max(if (hasChanceGrid) 1220f else 500f, 330 + gridHeight + 90 + comboRows * comboRowHeight + 70) + noteShift
    val bitmap = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(scale, scale)

    canvas.drawColor(imgColor("#f8fafc"))
    canvas.drawText("Reporte de Ventas - ${data.drawName}", width / 2, 68f, imgPaint(true, 42f, "#0f172a", Paint.Align.CENTER))
    canvas.drawText("${data.drawTime} - ${data.date}", width / 2, 108f, imgPaint(false, 22f, "#64748b", Paint.Align.CENTER))
    if (!data.category.isNullOrEmpty()) {
        canvas.drawText("FILTRO: ${data.category.uppercase()}", width / 2, 136f, imgPaint(true, 18f, "#64748b", Paint.Align.CENTER))
    }
    if (!data.scopeNote.isNullOrEmpty()) {
        canvas.drawText(data.scopeNote, width / 2, 164f, imgPaint(false, 18f, "#64748b", Paint.Align.CENTER))
    }

    canvas.drawRect(margin, 154f + noteShift, width - margin, 154f + noteShift + 116f, Paint().apply { color = imgColor("#16a34a") })
    canvas.drawText(if (data.isExcess) "TOTAL EXCEDENTE" else "TOTAL VENDIDO", width / 2, 197f + noteShift, imgPaint(true, 20f, "#dcfce7", Paint.Align.CENTER))
    canvas.drawText(data.totalSold, width / 2, 252f + noteShift, imgPaint(true, 48f, "#ffffff", Paint.Align.CENTER))

    val gridX = margin
    val gridWidth = width - margin * 2
    var combosY = 300f + noteShift
    if (hasChanceGrid) {
        val contentY = 290f + noteShift
        canvas.drawText(
            if (data.isExcess) "GRID DE EXCEDENTES" else "GRID DE CHANCES", gridX, contentY,
            imgPaint(true, 26f, "#0f172a", Paint.Align.LEFT),
        )
        val topChanceNumbers = reportJsKeyOrder(sales)
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key }
        val cellGap = 8f
        val cellWidth = (gridWidth - cellGap * 9) / 10
        val cellHeight = 78f
        val fill = Paint()
        for (row in 0 until 10) {
            for (column in 0 until 10) {
                val number = (row * 10 + column).toString().padStart(2, '0')
                val amount = sales[number] ?: 0.0
                val x = gridX + column * (cellWidth + cellGap)
                val y = contentY + 26 + row * (cellHeight + cellGap)
                fill.color = imgColor(
                    when {
                        amount >= 100 -> "#15803d"
                        amount >= 10 -> "#22a447"
                        amount > 0 -> "#88c34a"
                        else -> "#dbe3ef"
                    },
                )
                canvas.drawRect(x, y, x + cellWidth, y + cellHeight, fill)
                canvas.drawText(number, x + cellWidth / 2, y + 34, imgPaint(true, 27f, "#3f3f46", Paint.Align.CENTER))
                if (amount > 0) {
                    val color = when {
                        number in topChanceNumbers -> "#ff1f1f"
                        amount < 10 -> "#111827"
                        else -> "#ffffff"
                    }
                    canvas.drawText("${reportPieces(amount)} PCS", x + cellWidth / 2, y + 64, imgPaint(true, 26f, color, Paint.Align.CENTER))
                }
            }
        }
        combosY = contentY + 26 + gridHeight
    }

    val comboGap = 54f
    val comboWidth = 220f
    val comboRowWidth = comboColumns * comboWidth + (comboColumns - 1) * comboGap
    val comboStartX = gridX + (gridWidth - comboRowWidth) / 2
    val comboStartY = combosY + 34
    val showCombinations = data.category != "Chances" && data.category != "Excedentes"
    if (data.combinations.isNotEmpty() || showCombinations) {
        canvas.drawText("COMBINACIONES VENDIDAS", gridX, combosY + 18, imgPaint(true, 24f, "#0f172a", Paint.Align.LEFT))
    }
    if (data.combinations.isEmpty()) {
        if (showCombinations) {
            canvas.drawText("Sin combinaciones vendidas.", comboStartX, comboStartY + 24, imgPaint(false, 22f, "#94a3b8", Paint.Align.LEFT))
        }
    } else {
        val boxFill = Paint()
        val boxStroke = Paint().apply {
            color = imgColor("#cbd5e1")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        data.combinations.forEachIndexed { index, item ->
            val column = index % comboColumns
            val comboRow = index / comboColumns
            val x = comboStartX + column * (comboWidth + comboGap)
            val y = comboStartY + comboRow * comboRowHeight
            boxFill.color = imgColor(if (index % 2 == 0) "#ffffff" else "#eef2f7")
            canvas.drawRect(x, y, x + comboWidth, y + 46, boxFill)
            canvas.drawRect(x, y, x + comboWidth, y + 46, boxStroke)
            val labelPaint = imgPaint(true, 19f, "#0f172a", Paint.Align.LEFT)
            val labelWidth = labelPaint.measureText(item.label)
            val maxLabel = comboWidth * 0.53f
            if (labelWidth > maxLabel) {
                // canvas fillText(maxWidth) condenses the text horizontally.
                canvas.save()
                canvas.scale(maxLabel / labelWidth, 1f, x + 12, y + 30)
                canvas.drawText(item.label, x + 12, y + 30, labelPaint)
                canvas.restore()
            } else {
                canvas.drawText(item.label, x + 12, y + 30, labelPaint)
            }
            canvas.drawText(
                item.detail, x + 12 + min(labelWidth, maxLabel) + 12, y + 30,
                imgPaint(true, 20f, if (index < 3) "#ff1f1f" else "#15803d", Paint.Align.LEFT),
            )
        }
    }

    canvas.drawText("BalotasPa", width / 2, height - 24, imgPaint(false, 16f, "#94a3b8", Paint.Align.CENTER))
    bitmap
}
