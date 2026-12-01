package com.byrios.balotaspa.ui.pages.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.core.calculateTicketSalesForDraw
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getBusinessDate
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.pages.reports.RptColor
import com.byrios.balotaspa.ui.webText

internal data class DashboardRow(val id: String, val label: String, val sales: Double, val utility: Double)

internal data class DashboardData(
    val sales: Double,
    val prizes: Double,
    val commission: Double,
    val utility: Double,
    val ticketCount: Int,
    val sellers: List<DashboardRow>,
    val draws: List<DashboardRow>,
)

/** `${value < 0 ? '−' : ''}$${formatCurrency(Math.abs(value))}` (uses U+2212 minus like the web). */
internal fun dashboardMoney(value: Double): String =
    "${if (value < 0) "\u2212" else ""}$${formatCurrency(kotlin.math.abs(value))}"

/** Port of useDashboardData in DashboardPage.tsx. */
internal fun dashboardComputeData(
    tickets: List<Ticket>,
    users: List<AppUser>,
    draws: List<Draw>,
    settings: AppSettings,
    scopeUserId: String?,
): DashboardData {
    val today = getBusinessDate()
    val bySeller = LinkedHashMap<String, DashboardRow>()
    val byDraw = LinkedHashMap<String, DashboardRow>()
    var sales = 0.0
    var prizes = 0.0
    var commission = 0.0
    var ticketCount = 0

    tickets.forEach { ticket ->
        if (getBusinessDate(ticket.timestamp) != today) return@forEach
        if (scopeUserId != null && ticket.userId != scopeUserId) return@forEach
        val sellerId = ticket.userId?.takeIf { it.isNotEmpty() } ?: ticket.sellerId?.takeIf { it.isNotEmpty() } ?: "unknown"
        val sellerName = users.firstOrNull { it.id == ticket.userId }?.name?.takeIf { it.isNotEmpty() }
            ?: ticket.sellerName.takeIf { it.isNotEmpty() }
            ?: "Usuario"
        val rate = ticket.commissionRateApplied
            ?: users.firstOrNull { it.sellerId == ticket.sellerId }?.commission
            ?: settings.commissionRate
        var ticketSales = 0.0

        draws.filter { it.id in ticket.drawIds }.forEach { draw ->
            val drawSales = calculateTicketSalesForDraw(ticket, draw.id)
            if (drawSales <= 0) return@forEach
            val drawPrizes = if (hasCompleteDrawResults(draw)) calculateTicketPayoutForDraw(ticket, draw, settings) else 0.0
            val drawCommission = drawSales * rate
            val drawUtility = drawSales - drawPrizes - drawCommission

            val seller = bySeller[sellerId] ?: DashboardRow(sellerId, sellerName, 0.0, 0.0)
            bySeller[sellerId] = seller.copy(sales = seller.sales + drawSales, utility = seller.utility + drawUtility)

            val drawRow = byDraw[draw.id] ?: DashboardRow(
                draw.id,
                "${draw.name}${if (draw.drawTime.isNotEmpty()) " ${formatAMPM(draw.drawTime)}" else ""}",
                0.0,
                0.0,
            )
            byDraw[draw.id] = drawRow.copy(sales = drawRow.sales + drawSales, utility = drawRow.utility + drawUtility)

            sales += drawSales
            prizes += drawPrizes
            commission += drawCommission
            ticketSales += drawSales
        }
        if (ticketSales > 0) ticketCount += 1
    }

    return DashboardData(
        sales = sales,
        prizes = prizes,
        commission = commission,
        utility = sales - prizes - commission,
        ticketCount = ticketCount,
        sellers = bySeller.values.sortedByDescending { it.sales },
        draws = byDraw.values.sortedByDescending { it.sales },
    )
}

private val DashboardRose700 = Color(0xFFBE123C)

/** Port of DashboardReceipt (w-[600px] bg-white p-8), captured as PNG for sharing. */
@Composable
internal fun DashboardReceipt(data: DashboardData, date: String, time: String, scopeLabel: String) {
    Column(Modifier.width(600.dp).background(Color.White).padding(32.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("BALOTASPA", style = webText(TwSize.xl, FontWeight.Black, Tw.slate900, Tracking.tight))
                Spacer(Modifier.height(4.dp))
                Text("¿CÓMO VA EL NEGOCIO?", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate500, Tracking.widest))
                Spacer(Modifier.height(4.dp))
                Text(scopeLabel.uppercase(), style = webText(TwSize.xs, FontWeight.Black, Tw.slate700, Tracking.widest))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(date, style = webText(TwSize.xs, FontWeight.Bold, Tw.slate600), textAlign = TextAlign.End)
                Spacer(Modifier.height(4.dp))
                Text("Corte $time", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate600), textAlign = TextAlign.End)
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tw.slate200))

        Spacer(Modifier.height(16.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (data.utility >= 0) RptColor.emerald700 else DashboardRose700)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "UTILIDAD DE HOY",
                style = webText(TwSize.xs, FontWeight.Black, Color.White.copy(alpha = 0.8f), Tracking.widest),
            )
            Spacer(Modifier.height(4.dp))
            Text(dashboardMoney(data.utility), style = webText(TwSize.x4l, FontWeight.Black, Color.White).copy(lineHeight = 40.sp))
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DashboardReceiptStat("Ventas", "$${formatCurrency(data.sales)}", Tw.slate900, Modifier.weight(1f))
            DashboardReceiptStat("Premios", dashboardMoney(data.prizes), DashboardRose700, Modifier.weight(1f))
            DashboardReceiptStat("Comisión", dashboardMoney(data.commission), RptColor.blue700, Modifier.weight(1f))
            DashboardReceiptStat("Tickets", data.ticketCount.toString(), Tw.slate900, Modifier.weight(1f))
        }
    }
}


@Composable
private fun DashboardReceiptStat(label: String, value: String, color: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier
            .clip(shape)
            .border(1.dp, Tw.slate200, shape)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label.uppercase(), style = webText(TwSize.x9, FontWeight.Black, Tw.slate500, Tracking.widest), textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(value, style = webText(TwSize.base, FontWeight.Black, color), textAlign = TextAlign.Center)
    }
}
