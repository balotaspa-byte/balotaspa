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
import com.byrios.balotaspa.core.BackedTicket
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.principalTotals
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

internal fun settlementComputeStats(backing: List<BackedTicket>): SettlementStats {
    val summary = backing.groupBy { it.draw }.mapNotNull { (draw, rows) ->
        val totals = rows.principalTotals()
        if (totals.sales == 0.0 && totals.prizes == 0.0 && totals.commission == 0.0) return@mapNotNull null
        SettlementDrawSummary(
            drawId = draw.id,
            drawName = draw.name,
            drawTime = if (draw.drawTime.isNotEmpty()) formatAMPM(draw.drawTime) else "",
            sales = totals.sales,
            prizes = totals.prizes,
            commission = totals.commission,
            utility = totals.utility,
        )
    }
    val sales = toFixed2(summary.sumOf { it.sales })
    val commission = toFixed2(summary.sumOf { it.commission })
    return SettlementStats(
        sales = sales,
        prizes = toFixed2(summary.sumOf { it.prizes }),
        commission = commission,
        netProfit = toFixed2(summary.sumOf { it.utility }),
        commissionRate = if (sales > 0) commission / sales * 100 else 0.0,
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
