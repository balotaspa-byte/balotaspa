package com.byrios.balotaspa.ui.pages.ticket

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.DrawEntryGroup
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.print.PAPER_DOTS
import com.byrios.balotaspa.ui.datedDrawName
import com.byrios.balotaspa.ui.qrBitmap
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Port of src/utils/thermalReceipt.ts + src/utils/thermalReceiptImage.ts.

private const val TICKET_RECEIPT_EXTRA_WIDTH_MM = 4
private const val TICKET_SIDE_MARGIN_COLUMNS = 1
private val TICKET_COLUMNS_BY_WIDTH = mapOf(48 to 28, 58 to 32, 72 to 42, 76 to 44, 80 to 48, 112 to 64)

/** Origin used by the Capacitor build of the web (`window.location.origin`). */
private const val TICKET_QR_ORIGIN = "https://localhost"

internal fun ticketReceiptColumns(paperWidth: Int): Int = TICKET_COLUMNS_BY_WIDTH[paperWidth] ?: 32

private fun ticketContentColumns(paperWidth: Int): Int = ticketReceiptColumns(paperWidth) - TICKET_SIDE_MARGIN_COLUMNS * 2

private val COMBINING_MARKS = Regex("[\\u0300-\\u036f]")
private val NON_PRINTABLE_ASCII = Regex("[^\\x20-\\x7E]")
private val WHITESPACE = Regex("\\s+")

private fun ticketStrip(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace(NON_PRINTABLE_ASCII, "")
        .replace(WHITESPACE, " ")
        .trim()

private fun ticketWrapText(value: String, width: Int): List<String> {
    val text = ticketStrip(value)
    if (text.isEmpty()) return listOf("")
    val lines = mutableListOf<String>()
    var line = ""
    text.split(" ").forEach { word ->
        if (word.length > width) {
            if (line.isNotEmpty()) lines.add(line)
            line = ""
            var offset = 0
            while (offset < word.length) {
                val part = word.substring(offset, min(word.length, offset + width))
                if (part.length == width) lines.add(part) else line = part
                offset += width
            }
            return@forEach
        }
        val candidate = if (line.isNotEmpty()) "$line $word" else word
        if (candidate.length > width) {
            lines.add(line)
            line = word
        } else {
            line = candidate
        }
    }
    if (line.isNotEmpty()) lines.add(line)
    return lines
}

private fun ticketWrapPlayItems(items: List<String>, width: Int): List<String> {
    val lines = mutableListOf<String>()
    var line = ""
    items.forEach { item ->
        val candidate = if (line.isNotEmpty()) "$line | $item" else item
        if (candidate.length > width && line.isNotEmpty()) {
            lines.add(line)
            line = item
        } else {
            line = candidate
        }
    }
    if (line.isNotEmpty()) lines.add(line)
    return lines
}

private fun ticketCenter(value: String, width: Int): String {
    val text = ticketStrip(value).take(width)
    val left = floor((width - text.length) / 2.0).toInt()
    return " ".repeat(max(0, left)) + text
}

private fun ticketColumns(left: String, right: String, width: Int): String {
    val safeLeft = ticketStrip(left).take(width)
    val safeRight = ticketStrip(right).take(width)
    return safeLeft + " ".repeat(max(1, width - safeLeft.length - safeRight.length)) + safeRight
}

private val EMBEDDED_TIME = Regex("\\b\\d{1,2}(?::\\d{2})?\\s*(?:AM|PM|MD|MN)\\b", RegexOption.IGNORE_CASE)
private val HEADING_SEPARATORS = Regex("[|·()-]")

private fun ticketDrawHeading(drawName: String, drawTime: String?): String {
    val cleanedName = ticketStrip(drawName.ifEmpty { "Sorteo" })
    val embeddedTime = EMBEDDED_TIME.find(cleanedName)?.value
    val title = if (embeddedTime != null) {
        cleanedName.replaceFirst(embeddedTime, "").replace(HEADING_SEPARATORS, " ").replace(WHITESPACE, " ").trim()
    } else {
        cleanedName
    }
    val time = if (!drawTime.isNullOrEmpty()) formatAMPM(drawTime) else embeddedTime
    return listOfNotNull(time, title).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "Sorteo" }
}

private val ES_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d/M/yyyy", Locale.forLanguageTag("es-ES"))
private val ES_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.forLanguageTag("es-ES"))

private fun ticketLocalDate(timestamp: Long): String =
    ES_DATE.format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))

private fun ticketLocalTime(timestamp: Long): String =
    ES_TIME.format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))

private fun Ticket.thermalDrawHeading(group: DrawEntryGroup, draws: List<Draw>): String {
    val draw = draws.firstOrNull { it.id == group.drawId }
    val name = group.drawName.ifEmpty { draw?.name?.ifEmpty { null } ?: "Sorteo" }
    return datedDrawName(ticketDrawHeading(name, draw?.drawTime))
}

/** Port of formatThermalReceipt (text layout by paper columns). */
internal fun formatTicketThermalReceipt(ticket: Ticket, draws: List<Draw>, paperWidth: Int = 58): String {
    val width = ticketContentColumns(paperWidth)
    val groups = normalizeTicketDrawEntries(ticket)
    val lines = mutableListOf<String>()
    lines += ticketCenter("BALOTASPA", width)
    lines += ticketCenter("COMPROBANTE DE VENTA", width)
    lines += "-".repeat(width)
    lines += ticketWrapText("Fecha: ${ticketLocalDate(ticket.timestamp)}", width)
    lines += ticketWrapText("Hora: ${ticketLocalTime(ticket.timestamp)}", width)
    lines += ticketWrapText("Cliente: ${getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id)}", width)
    lines += ticketWrapText("Vendedor: ${ticket.sellerName.ifEmpty { "N/A" }}", width)
    lines += "Ticket: ${ticket.id.take(12).uppercase(Locale.ROOT)}"
    lines += "-".repeat(width)

    groups.forEach { group ->
        lines += ticketWrapText(ticket.thermalDrawHeading(group, draws), width)

        val items = group.entries.map { entry ->
            val number = ticketStrip(formatPlayNumberForDisplay(entry.number, entry.type))
            if (entry.type == GameType.CHANCE) {
                "${jsNumberToString(entry.pieces)}x$number"
            } else {
                val type = if (entry.type == GameType.PALE) "PL" else "BL"
                "$type $number"
            }
        }
        lines += ticketWrapPlayItems(items, width)
        lines += ticketColumns("TX: ${ticket.id.take(8)}", "$${formatCurrency(group.subtotal)}", width)
        val groupPrize = group.entries.sumOf { it.prize ?: 0.0 }
        if (groupPrize > 0) lines += ticketColumns("PREMIO", "$${formatCurrency(groupPrize)}", width)
        lines += ".".repeat(width)
    }

    val totalPrize = ticket.totalPrize ?: 0.0
    if (totalPrize > 0) lines += ticketColumns("TOTAL PREMIOS", "$${formatCurrency(totalPrize)}", width)
    lines += "-".repeat(width)
    lines += ticketColumns("TOTAL", "$${formatCurrency(ticket.total)}", width)
    lines += "-".repeat(width)
    lines += ticketWrapText("Sin comprobante no se pagan premios.", width).map { ticketCenter(it, width) }
    lines += ticketCenter("GRACIAS POR SU COMPRA", width)
    lines += ""

    return lines.joinToString("\n") { if (it.isNotEmpty()) " ".repeat(TICKET_SIDE_MARGIN_COLUMNS) + it else it }
}

private val BOLD_PREFIX = Regex("^(TX:|PREMIO|TOTAL)", RegexOption.IGNORE_CASE)

/** Port of getThermalReceiptBoldLines. */
private fun ticketThermalBoldLines(ticket: Ticket, draws: List<Draw>, paperWidth: Int, receipt: String): Set<String> {
    val width = ticketContentColumns(paperWidth)
    val headings = normalizeTicketDrawEntries(ticket).flatMap { group ->
        ticketWrapText(ticket.thermalDrawHeading(group, draws), width)
            .map { it.trim() }
    }
    val header = listOf(
        ticketCenter("BALOTASPA", width),
        ticketCenter("COMPROBANTE DE VENTA", width),
    ) +
        ticketWrapText("Fecha: ${ticketLocalDate(ticket.timestamp)}", width) +
        ticketWrapText("Hora: ${ticketLocalTime(ticket.timestamp)}", width) +
        ticketWrapText("Cliente: ${getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id)}", width) +
        ticketWrapText("Vendedor: ${ticket.sellerName.ifEmpty { "N/A" }}", width) +
        listOf("Ticket: ${ticket.id.take(12).uppercase(Locale.ROOT)}")
    val prefixed = receipt.split("\n").filter { BOLD_PREFIX.containsMatchIn(it.trim()) }.map { it.trim() }
    return (header + headings + prefixed).map { it.trim() }.toSet()
}

// ---------------------------------------------------------------------------
// Image (thermalReceiptImage.ts)
// ---------------------------------------------------------------------------

private const val IMG_MAX_OUTPUT_DIMENSION = 24000.0
private const val IMG_MAX_PIXEL_AREA = 24000000.0
private const val IMG_SIDE_MARGIN = 12f
private const val IMG_FONT_SIZE = 18f
private const val IMG_LINE_HEIGHT = 25f
private const val IMG_HEADER_FONT_SIZE = 14f
private const val IMG_HEADER_LINE_HEIGHT = 17f
private const val IMG_QR_SIZE = 112f

private fun ticketImageWrap(value: String, maxChars: Int): List<String> {
    val words = value.split(WHITESPACE).filter { it.isNotEmpty() }
    val lines = mutableListOf<String>()
    var line = ""
    words.forEach { word ->
        if (word.length > maxChars) {
            if (line.isNotEmpty()) lines.add(line)
            line = ""
            var offset = 0
            while (offset < word.length) {
                val part = word.substring(offset, min(word.length, offset + maxChars))
                if (part.length == maxChars) lines.add(part) else line = part
                offset += maxChars
            }
            return@forEach
        }
        val candidate = if (line.isNotEmpty()) "$line $word" else word
        if (candidate.length > maxChars) {
            lines.add(line)
            line = word
        } else {
            line = candidate
        }
    }
    if (line.isNotEmpty()) lines.add(line)
    return lines
}

private fun ticketHeaderMetadata(ticket: Ticket, paperWidth: Int): List<String> {
    val columns = ticketReceiptColumns(paperWidth)
    val dateTime = "${ticketLocalDate(ticket.timestamp)} ${ticketLocalTime(ticket.timestamp)}"
    return listOf("LOTERIA - COMPROBANTE") +
        ticketImageWrap(dateTime, columns) +
        ticketImageWrap("CLIENTE: ${getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id)}", min(columns, 28)) +
        ticketImageWrap("VENDEDOR: ${ticket.sellerName.ifEmpty { "N/A" }}", min(columns, 28)) +
        listOf("TX: ${ticket.id.take(8).uppercase(Locale.ROOT)}")
}

/** Logical (CSS px) width of the receipt image, like the web canvas before the pixel ratio. */
private fun ticketImageWidth(paperWidth: Int): Int =
    (ticketReceiptColumns(paperWidth) * 12 * ((paperWidth + TICKET_RECEIPT_EXTRA_WIDTH_MM).toDouble() / paperWidth)).roundToInt()

/**
 * Port of createThermalReceiptImages: draws the receipt with Android Canvas.
 * [forPrinter] renders it exactly at [PAPER_DOTS] width; otherwise uses the web pixel ratio (max 3x).
 */
internal fun createTicketThermalBitmap(ticket: Ticket, draws: List<Draw>, paperWidth: Int, forPrinter: Boolean = false): Bitmap {
    val imageWidth = ticketImageWidth(paperWidth)
    val headerLines = ticketHeaderMetadata(ticket, paperWidth)
    val receipt = formatTicketThermalReceipt(ticket, draws, paperWidth)
    val fullTextLines = receipt.split("\n")
    val boldLines = ticketThermalBoldLines(ticket, draws, paperWidth, receipt)
    val ticketLineIndex = fullTextLines.indexOfFirst { it.trimStart().startsWith("Ticket:") }
    val bodyLines = fullTextLines.drop(if (ticketLineIndex >= 0) ticketLineIndex + 2 else 0)

    val metadataColumns = max(12, floor((imageWidth - IMG_SIDE_MARGIN * 2 - IMG_QR_SIZE - 12) / (IMG_HEADER_FONT_SIZE * 0.6)).toInt())
    val wrappedHeader = headerLines.flatMap { ticketImageWrap(it, metadataColumns) }
    val headerHeight = max(IMG_QR_SIZE, wrappedHeader.size * IMG_HEADER_LINE_HEIGHT) + 12
    val imageHeight = IMG_SIDE_MARGIN * 2 + headerHeight + IMG_FONT_SIZE + bodyLines.size * IMG_LINE_HEIGHT

    val ratio = if (forPrinter) {
        (PAPER_DOTS[paperWidth] ?: 384).toDouble() / imageWidth
    } else {
        minOf(
            3.0,
            IMG_MAX_OUTPUT_DIMENSION / imageWidth,
            IMG_MAX_OUTPUT_DIMENSION / imageHeight,
            sqrt(IMG_MAX_PIXEL_AREA / (imageWidth * imageHeight)),
        )
    }
    val pixelWidth = if (forPrinter) (PAPER_DOTS[paperWidth] ?: 384) else max(1, floor(imageWidth * ratio).toInt())
    val pixelHeight = max(1, floor(imageHeight * ratio).toInt())
    val bitmap = Bitmap.createBitmap(pixelWidth, pixelHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    canvas.scale(pixelWidth.toFloat() / imageWidth, pixelHeight.toFloat() / imageHeight)

    val qr = qrBitmap("$TICKET_QR_ORIGIN/ticket/${ticket.id}", 384, ErrorCorrectionLevel.M, 0)
    canvas.drawBitmap(
        qr,
        null,
        RectF(IMG_SIDE_MARGIN, IMG_SIDE_MARGIN, IMG_SIDE_MARGIN + IMG_QR_SIZE, IMG_SIDE_MARGIN + IMG_QR_SIZE),
        Paint(),
    )
    qr.recycle()

    val boldTypeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        typeface = boldTypeface
        textSize = IMG_HEADER_FONT_SIZE
    }
    val metadataX = IMG_SIDE_MARGIN + IMG_QR_SIZE + 12
    wrappedHeader.forEachIndexed { index, line ->
        canvas.drawText(line, metadataX, IMG_SIDE_MARGIN + IMG_HEADER_FONT_SIZE + index * IMG_HEADER_LINE_HEIGHT, headerPaint)
    }

    val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        typeface = Typeface.MONOSPACE
        textSize = IMG_FONT_SIZE
    }
    val boldPaint = Paint(regularPaint).apply { typeface = boldTypeface }
    val bodyStartY = IMG_SIDE_MARGIN + headerHeight + IMG_FONT_SIZE
    bodyLines.forEachIndexed { index, line ->
        val paint = if (boldLines.contains(line.trim())) boldPaint else regularPaint
        canvas.drawText(line, IMG_SIDE_MARGIN, bodyStartY + index * IMG_LINE_HEIGHT, paint)
    }
    return bitmap
}
