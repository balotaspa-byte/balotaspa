package com.byrios.balotaspa.ui.pages.ticket

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.PrizeResult
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.calculateEntryPrize
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.getPrizePositionLabel
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.QrCodeImage
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.datedDrawName
import com.byrios.balotaspa.ui.receiptSaleDate
import com.byrios.balotaspa.ui.webText
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.composables.icons.lucide.R as LR

internal object ReceiptColors {
    val violet700 = Color(0xFF6D28D9)
    val violet200 = Color(0xFFDDD6FE)
    val slate50 = Color(0xFFF8FAFC)
    val slate100 = Color(0xFFF1F5F9)
    val slate200 = Color(0xFFE2E8F0)
    val slate300 = Color(0xFFCBD5E1)
    val amber50 = Color(0xFFFFFBEB)
    val amber100 = Color(0xFFFEF3C7)
    val amber400 = Color(0xFFFBBF24)
    val amber700 = Color(0xFFB45309)
    val amber900 = Color(0xFF78350F)
    val orange600 = Color(0xFFEA580C)
    val orange700 = Color(0xFFC2410C)
    val emerald700 = Color(0xFF047857)
    val rose700 = Color(0xFFBE123C)
}

private val RECEIPT_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm:ss a", Locale.US)

private fun receiptEntryTypeAbbr(type: GameType): String = when (type) {
    GameType.PALE -> "PL"
    GameType.BILLETE_ESPECIAL -> "BE"
    GameType.BILLETE -> "BL"
    GameType.CHANCE -> "CH"
}

/** Dashed horizontal line (border-dashed) drawn at the top and/or bottom of the node. */
internal fun Modifier.receiptDashedEdges(color: Color, top: Boolean, bottom: Boolean): Modifier = this.drawBehind {
    val stroke = 1.dp.toPx()
    val effect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
    if (top) drawLine(color, Offset(0f, stroke / 2), Offset(size.width, stroke / 2), stroke, pathEffect = effect)
    if (bottom) drawLine(color, Offset(0f, size.height - stroke / 2), Offset(size.width, size.height - stroke / 2), stroke, pathEffect = effect)
}

private fun Modifier.receiptBottomBorder(color: Color): Modifier = this.drawBehind {
    val stroke = 1.dp.toPx()
    drawLine(color, Offset(0f, size.height - stroke / 2), Offset(size.width, size.height - stroke / 2), stroke)
}

private data class ReceiptSection(
    val drawId: String,
    val drawName: String,
    val entries: List<Entry>,
    val subtotal: Double,
    val draw: Draw?,
    val resultsAvailable: Boolean,
    val drawPrize: Double,
)

/** Port of src/components/Sales/TicketReceipt.tsx. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TicketReceiptView(
    ticket: Ticket,
    draws: List<Draw>,
    settings: AppSettings,
    useStoredPrizes: Boolean,
    modifier: Modifier = Modifier,
) {
    fun prizeFor(entry: Entry, draw: Draw?): PrizeResult {
        if (useStoredPrizes || draw == null) return PrizeResult(entry.prize ?: 0.0, entry.winningPosition)
        return calculateEntryPrize(entry, draw, settings)
    }

    val groups = normalizeTicketDrawEntries(ticket)
    val sections = groups.map { group ->
        val draw = draws.firstOrNull { it.id == group.drawId }
        val available = draw != null && hasCompleteDrawResults(draw)
        val stored = group.entries.sumOf { it.prize ?: 0.0 }
        val drawPrize = when {
            useStoredPrizes && groups.size == 1 -> ticket.totalPrize ?: stored
            useStoredPrizes || !available -> stored
            else -> group.entries.sumOf { prizeFor(it, draw).prize }
        }
        ReceiptSection(group.drawId, group.drawName, group.entries, group.subtotal, draw, available, drawPrize)
    }
    val sectionTotal = sections.sumOf { it.drawPrize }
    val totalPrize = if (sectionTotal != 0.0) sectionTotal
    else if (sections.size == 1 && !sections[0].resultsAvailable) ticket.totalPrize ?: 0.0
    else 0.0
    val hasPrize = totalPrize > 0
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(ticket.timestamp).atZone(zone)

    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 600.dp)
            .background(Color.White)
            .padding(horizontal = 20.dp, vertical = 28.dp),
    ) {
        // Header
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    "BALOTASPA",
                    style = webText(32.sp, FontWeight.Black, ReceiptColors.violet700, Tracking.tight).copy(lineHeight = 32.sp),
                )
                Spacer(Modifier.height(4.dp))
                Text("COMPROBANTE", style = webText(10.sp, FontWeight.Black, Tw.slate400, 0.2.em))
                Spacer(Modifier.height(20.dp))
                ticket.receiptSaleDate()?.let {
                    ReceiptLabelValue("FECHA DE VENTA:", it)
                    Spacer(Modifier.height(8.dp))
                }
                ReceiptLabelValue("HORA DE VENTA:", RECEIPT_TIME.format(time))
            }
            Spacer(Modifier.width(16.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, ReceiptColors.slate100, RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(8.dp),
            ) {
                QrCodeImage(ticket.id, 82.dp, level = ErrorCorrectionLevel.H)
            }
        }

        if (hasPrize) {
            ReceiptGap()
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ReceiptColors.amber100)
                    .border(2.dp, ReceiptColors.amber400, RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("¡GANADOR!", style = webText(10.sp, FontWeight.Black, ReceiptColors.amber700, 0.2.em), textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Premio total: $${formatCurrency(totalPrize)}",
                    style = webText(24.sp, FontWeight.Black, ReceiptColors.amber900),
                    textAlign = TextAlign.Center,
                )
            }
        }

        ReceiptGap()
        Column(
            Modifier
                .fillMaxWidth()
                .receiptDashedEdges(ReceiptColors.slate200, top = true, bottom = true)
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReceiptPartyRow("CLIENTE:", getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id))
            ReceiptPartyRow("VENDEDOR:", ticket.sellerName.ifEmpty { "---" })
        }

        ReceiptGap()
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            sections.forEach { section ->
                ReceiptDrawSection(ticket, section) { entry -> prizeFor(entry, section.draw) }
            }
        }

        ReceiptGap()
        Spacer(Modifier.weight(1f))
        Column(
            Modifier
                .fillMaxWidth()
                .receiptDashedEdges(ReceiptColors.slate300, top = true, bottom = false)
                .padding(top = 20.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ReceiptColors.violet700)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("TOTAL:", style = webText(14.sp, FontWeight.Black, Color.White, Tracking.widest))
                Text("$${formatCurrency(ticket.total)}", style = webText(30.sp, FontWeight.Black, Color.White))
            }
        }

        ReceiptGap()
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ReceiptColors.slate50)
                .border(1.dp, ReceiptColors.slate100, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            LIcon(LR.drawable.lucide_ic_circle_alert, Modifier.padding(top = 2.dp), 16.dp, Tw.amber500)
            Spacer(Modifier.width(12.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Black, color = ReceiptColors.rose700)) { append("IMPORTANTE:") }
                    append(" Sin comprobante no se pagan premios.")
                },
                style = webText(11.sp, FontWeight.Bold, Tw.slate700).copy(lineHeight = 11.sp * 1.625f),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false),
            )
        }

        ReceiptGap()
        Text(
            "¡GRACIAS POR SU COMPRA!",
            style = webText(10.sp, FontWeight.Black, Tw.slate400, 0.3.em).copy(fontStyle = FontStyle.Italic),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        )
    }
}

@Composable
private fun ReceiptGap(height: Dp = 20.dp) {
    Spacer(Modifier.height(height))
}

@Composable
private fun ReceiptLabelValue(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = webText(12.sp, FontWeight.Normal, Tw.slate500))
        Spacer(Modifier.width(20.dp))
        Text(value, style = webText(12.sp, FontWeight.Bold, Tw.slate900))
    }
}

@Composable
private fun ReceiptPartyRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = webText(14.sp, FontWeight.Normal, Tw.slate900))
        Spacer(Modifier.width(12.dp))
        Text(
            value.uppercase(),
            style = webText(14.sp, FontWeight.Black, Tw.slate900),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiptDrawSection(ticket: Ticket, section: ReceiptSection, prizeFor: (Entry) -> PrizeResult) {
    val drawName = section.drawName.ifEmpty { "Sorteo" }
    val drawTime = section.draw?.drawTime
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().receiptBottomBorder(ReceiptColors.violet200).padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LIcon(LR.drawable.lucide_ic_trending_up, size = 16.dp, tint = ReceiptColors.violet700)
            if (!drawTime.isNullOrEmpty()) {
                Text(formatAMPM(drawTime), style = webText(10.sp, FontWeight.Black, ReceiptColors.violet700))
            }
            Text(
                ticket.datedDrawName(drawName.uppercase()),
                style = webText(12.sp, FontWeight.Black, ReceiptColors.violet700, Tracking.tight),
                modifier = Modifier.weight(1f),
            )
            if (section.drawPrize > 0) {
                Text(
                    "PREMIO: $${formatCurrency(section.drawPrize)}",
                    style = webText(10.sp, FontWeight.Black, ReceiptColors.emerald700),
                )
            }
        }

        val results = section.draw?.results
        if (section.resultsAvailable && results != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ReceiptColors.slate50)
                    .border(1.dp, ReceiptColors.amber100, RoundedCornerShape(12.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                results.withIndex().chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (index, result) ->
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "${getPrizePositionLabel(index)} premio".uppercase(),
                                    style = webText(8.sp, FontWeight.Black, Tw.slate400),
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    result,
                                    style = webText(
                                        14.sp,
                                        FontWeight.Black,
                                        when (index) {
                                            0 -> ReceiptColors.amber700
                                            2 -> ReceiptColors.orange600
                                            else -> Tw.slate500
                                        },
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                val header = webText(9.sp, FontWeight.Black, Tw.slate400)
                Text("NÚMERO", style = header, modifier = Modifier.weight(0.40f))
                Text("TIPO", style = header, textAlign = TextAlign.Center, modifier = Modifier.weight(0.18f))
                Text("PZS", style = header, textAlign = TextAlign.Center, modifier = Modifier.weight(0.14f))
                Text("MONTO", style = header, textAlign = TextAlign.End, modifier = Modifier.weight(0.28f))
            }
            section.entries.forEachIndexed { index, entry ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(ReceiptColors.slate100))
                val outcome = prizeFor(entry)
                val winner = outcome.prize > 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (winner) ReceiptColors.amber50 else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        Modifier.weight(0.40f).padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            formatPlayNumberForDisplay(entry.number, entry.type),
                            style = webText(14.sp, FontWeight.Black, if (winner) ReceiptColors.orange700 else Tw.slate900, Tracking.wider),
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        val position = outcome.winningPosition
                        if (!position.isNullOrEmpty()) {
                            Text(
                                "($position)".uppercase(),
                                style = webText(8.sp, FontWeight.Black, ReceiptColors.violet700),
                                modifier = Modifier.padding(start = 4.dp).align(Alignment.CenterVertically),
                            )
                        }
                        if (winner) {
                            Text(
                                "$${formatCurrency(outcome.prize)}",
                                style = webText(9.sp, FontWeight.Black, ReceiptColors.orange700).copy(lineHeight = 16.sp),
                                maxLines = 1,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(ReceiptColors.amber100)
                                    .padding(horizontal = 4.dp),
                            )
                        }
                    }
                    Text(
                        receiptEntryTypeAbbr(entry.type),
                        style = webText(10.sp, FontWeight.Bold, Tw.slate500),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(0.18f),
                    )
                    Text(
                        "x${jsNumberToString(entry.pieces)}",
                        style = webText(14.sp, FontWeight.Bold, Tw.slate500),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(0.14f),
                    )
                    Text(
                        "$${formatCurrency(entry.amount)}",
                        style = webText(14.sp, FontWeight.Black, Tw.slate900),
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.28f),
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("TX: ${ticket.id.take(8).uppercase(Locale.ROOT)}", style = webText(9.sp, FontWeight.Bold, Tw.slate500))
            Spacer(Modifier.width(12.dp))
            Text(
                "SUBTOTAL: $${formatCurrency(section.subtotal)}",
                style = webText(10.sp, FontWeight.Black, Tw.slate900),
                textAlign = TextAlign.End,
            )
        }
    }
}
