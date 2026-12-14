package com.byrios.balotaspa.ui.pages.settlement

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.calculateEntryPrize
import com.byrios.balotaspa.core.calculateTicketSalesForDraw
import com.byrios.balotaspa.core.chanceCoverageNumber
import com.byrios.balotaspa.core.coveredChanceShare
import com.byrios.balotaspa.core.effectiveExcessThreshold
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getNormalizedDrawGroup
import com.byrios.balotaspa.core.toFixed2
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.pages.reports.RptColor
import com.byrios.balotaspa.ui.pages.reports.SettlementDrawSummary
import com.byrios.balotaspa.ui.webText
import java.time.LocalDate

internal data class SettlementStats(
    val sales: Double,
    val prizes: Double,
    val commission: Double,
    val netProfit: Double,
    val commissionRate: Double,
    val draws: List<SettlementDrawSummary>,
)

private data class SellerAmounts(val sales: Double, val prizes: Double, val commission: Double)

private fun coveredSellerAmounts(
    tickets: List<Ticket>,
    draw: Draw,
    settings: AppSettings,
    threshold: Double?,
    rateFor: (Ticket) -> Double,
): SellerAmounts {
    val groups = tickets.map { it to getNormalizedDrawGroup(it, draw.id) }
    val pieces = mutableMapOf<String, Double>()
    if (threshold != null) {
        for ((_, group) in groups) {
            for (entry in group?.entries.orEmpty()) {
                if (entry.type != GameType.CHANCE) continue
                val number = entry.chanceCoverageNumber
                pieces[number] = pieces.getOrDefault(number, 0.0) + entry.pieces
            }
        }
    }
    val shares = pieces.mapValues { (_, total) -> coveredChanceShare(total, threshold) }
    var sales = 0.0
    var prizes = 0.0
    var commission = 0.0
    for ((ticket, group) in groups) {
        var reduced = false
        var coveredAmount = 0.0
        for (entry in group?.entries.orEmpty()) {
            val share = if (entry.type == GameType.CHANCE) shares[entry.chanceCoverageNumber] ?: 1.0 else 1.0
            if (share < 1.0) reduced = true
            coveredAmount += entry.amount * share
            prizes += calculateEntryPrize(entry, draw, settings).prize * share
        }
        // Sin recorte se conserva el subtotal guardado, incluso en tickets antiguos sin detalle.
        val ticketSales = if (reduced) coveredAmount else group?.subtotal ?: calculateTicketSalesForDraw(ticket, draw.id)
        sales += ticketSales
        commission += ticketSales * rateFor(ticket)
    }
    return SellerAmounts(sales, prizes, commission)
}

internal fun settlementComputeStats(
    tickets: List<Ticket>,
    users: List<AppUser>,
    draws: List<Draw>,
    settings: AppSettings,
    scope: String,
    currentUser: AppUser,
): SettlementStats {
    val scoped = when {
        currentUser.role != UserRole.CEO || scope == "local" -> tickets.filter { it.userId == currentUser.id }
        scope == "global" -> tickets
        else -> tickets.filter { it.userId == scope }
    }
    val profiles = users.associateBy { it.id } + (currentUser.id to currentUser)
    val legacyProfiles = profiles.values.filter { it.sellerId != null }.associateBy { it.sellerId }
    var rawCommissionTotal = 0.0
    var rawSalesTotal = 0.0
    val summary = mutableListOf<SettlementDrawSummary>()
    draws.forEach { draw ->
        val bySeller = scoped.filter { draw.id in it.drawIds }.groupBy { it.userId }
        val amounts = bySeller.map { (id, sellerTickets) ->
            val profile = profiles[id]
            val threshold = effectiveExcessThreshold(profile?.excessThreshold, draw.excessThreshold)
            coveredSellerAmounts(sellerTickets, draw, settings, threshold) { ticket ->
                ticket.commissionRateApplied ?: profile?.commission
                    ?: legacyProfiles[ticket.sellerId]?.commission ?: settings.commissionRate
            }
        }
        // El global suma los mismos centavos que figuran en las liquidaciones individuales.
        val roundedSales = toFixed2(amounts.sumOf { toFixed2(it.sales) })
        val roundedPrizes = toFixed2(amounts.sumOf { toFixed2(it.prizes) })
        val roundedCommission = toFixed2(amounts.sumOf { toFixed2(it.commission) })
        if (roundedSales == 0.0 && roundedPrizes == 0.0 && roundedCommission == 0.0) return@forEach
        rawCommissionTotal += amounts.sumOf { it.commission }
        rawSalesTotal += amounts.sumOf { it.sales }
        summary += SettlementDrawSummary(
            drawId = draw.id,
            drawName = draw.name,
            drawTime = if (draw.drawTime.isNotEmpty()) formatAMPM(draw.drawTime) else "",
            sales = roundedSales,
            prizes = roundedPrizes,
            commission = roundedCommission,
            utility = toFixed2(roundedSales - roundedPrizes - roundedCommission),
        )
    }
    var totalSales = 0.0
    var totalPrizes = 0.0
    var totalCommission = 0.0
    var totalUtility = 0.0
    summary.forEach {
        totalSales += it.sales
        totalPrizes += it.prizes
        totalCommission += it.commission
        totalUtility += it.utility
    }
    return SettlementStats(
        sales = toFixed2(totalSales),
        prizes = toFixed2(totalPrizes),
        commission = toFixed2(totalCommission),
        netProfit = toFixed2(totalUtility),
        commissionRate = if (rawSalesTotal > 0) rawCommissionTotal / rawSalesTotal * 100 else 0.0,
        draws = summary,
    )
}

private val SettlementRose700 = Color(0xFFBE123C)

/** Port of SettlementReceipt.tsx (w-[600px] bg-white p-8), captured as PNG for sharing. */
@Composable
internal fun SettlementReceipt(
    operatorName: String?,
    date: String?,
    draws: List<SettlementDrawSummary>,
    coveredSales: Double,
    prizes: Double,
    commission: Double,
    netProfit: Double,
) {
    val isPositive = netProfit >= 0
    Column(Modifier.width(600.dp).background(Color.White).padding(32.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("BALOTASPA", style = webText(TwSize.xl, FontWeight.Black, Tw.slate900, Tracking.tight))
                Spacer(Modifier.height(4.dp))
                Text("LIQUIDACIÓN DEL DÍA", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate500, Tracking.widest))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    operatorName?.takeIf { it.isNotEmpty() } ?: "Usuario",
                    style = webText(TwSize.xs, FontWeight.Bold, Tw.slate600),
                    textAlign = TextAlign.End,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    date?.takeIf { it.isNotEmpty() } ?: LocalDate.now().toString(),
                    style = webText(TwSize.xs, FontWeight.Bold, Tw.slate600),
                    textAlign = TextAlign.End,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tw.slate200))

        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            SettlementReceiptRow("Ventas cubiertas", coveredSales, negative = false, last = false)
            SettlementReceiptRow("Premios", prizes, negative = true, last = false)
            SettlementReceiptRow("Comisión", commission, negative = true, last = true)
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (isPositive) RptColor.emerald700 else SettlementRose700)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("UTILIDAD", style = webText(TwSize.xs, FontWeight.Black, Color.White, Tracking.widest), modifier = Modifier.weight(1f))
            Text(
                "${if (isPositive) "+" else "\u2212"}$${formatCurrency(kotlin.math.abs(netProfit))}",
                style = webText(TwSize.x2l, FontWeight.Black, Color.White).copy(lineHeight = 32.sp),
            )
        }

        Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
            Text(
                "RESUMEN POR SORTEO",
                style = webText(TwSize.xs, FontWeight.Black, Tw.slate900, Tracking.widest),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            val headerStyle = webText(8.sp, FontWeight.Black, Tw.slate500)
            SettlementReceiptGrid(
                Modifier.padding(bottom = 4.dp),
                listOf("SORTEO", "VENDIDO", "PREMIOS", "COMISIÓN", "UTILIDAD"),
                List(5) { headerStyle },
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(Tw.slate300))
            if (draws.isNotEmpty()) {
                draws.forEach { draw ->
                    SettlementReceiptGrid(
                        Modifier.padding(vertical = 8.dp),
                        listOf(
                            draw.drawName,
                            "$${formatCurrency(draw.sales)}",
                            "$${formatCurrency(draw.prizes)}",
                            "$${formatCurrency(draw.commission)}",
                            "${if (draw.utility < 0) "-" else ""}$${formatCurrency(kotlin.math.abs(draw.utility))}",
                        ),
                        listOf(
                            webText(TwSize.x9, FontWeight.Bold, Tw.slate700),
                            webText(TwSize.x9, FontWeight.Bold, Tw.slate900),
                            webText(TwSize.x9, FontWeight.Bold, SettlementRose700),
                            webText(TwSize.x9, FontWeight.Bold, RptColor.blue700),
                            webText(TwSize.x9, FontWeight.Black, if (draw.utility >= 0) RptColor.emerald700 else SettlementRose700),
                        ),
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(RptColor.slate100))
                }
            } else {
                Text(
                    "No hay ventas cubiertas para esta fecha.",
                    style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun SettlementReceiptRow(label: String, value: Double, negative: Boolean, last: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = webText(TwSize.sm, FontWeight.Medium, Tw.slate600), modifier = Modifier.weight(1f))
            Text(
                "${if (negative) "\u2212" else ""}$${formatCurrency(value)}",
                style = webText(TwSize.sm, FontWeight.Bold, Tw.slate900),
            )
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(RptColor.slate100))
    }
}

/** grid-cols-[1.3fr_repeat(4,minmax(0,1fr))] gap-x-2 */
@Composable
private fun SettlementReceiptGrid(modifier: Modifier, cells: List<String>, styles: List<TextStyle>) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        cells.forEachIndexed { index, cell ->
            Text(
                cell,
                style = styles[index],
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(if (index == 0) 1.3f else 1f),
            )
        }
    }
}
