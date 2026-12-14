package com.byrios.balotaspa.ui.pages.stats

import com.byrios.balotaspa.core.BackedTicket
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.ExcessRow
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.chanceCoverageNumber
import com.byrios.balotaspa.core.getNearestOpenDrawId
import com.byrios.balotaspa.core.sortDrawsByActivity
import com.byrios.balotaspa.core.toFixed2
import java.math.BigDecimal

internal enum class StatsFilter(val label: String) { PRINCIPAL("Principal"), EXCESS("Excedentes") }

internal fun reportFilters(role: UserRole) =
    if (role == UserRole.VENDEDOR) listOf(StatsFilter.PRINCIPAL, StatsFilter.EXCESS) else listOf(StatsFilter.PRINCIPAL)

internal data class StatsActiveDraw(val draw: Draw, val tickets: List<BackedTicket>)

internal fun statsDrawsForReport(draws: List<Draw>, backing: List<BackedTicket>, nowMinutes: Int, scope: StatsScope, role: UserRole): List<StatsActiveDraw> {
    val byDraw = backing.filter { scope.includes(it.ticket) }.groupBy { it.draw.id }
    val active = draws.mapNotNull { draw ->
        val tickets = byDraw[draw.id].orEmpty()
        val visible = tickets.any { row ->
            row.plays.any { it.entry.type == GameType.CHANCE && (it.pieces > 0 || (role == UserRole.VENDEDOR && it.excessPieces > 0)) }
        }
        if (visible || (!scope.isGlobal && draw.isActive)) StatsActiveDraw(draw, tickets) else null
    }
    val byId = active.associateBy { it.draw.id }
    val ordered = sortDrawsByActivity(active.map { it.draw }, nowMinutes, getNearestOpenDrawId(draws.filter { it.isActive }, nowMinutes))
    val recent = active.sortedByDescending { item -> item.tickets.maxOfOrNull { it.ticket.timestamp } ?: 0L }
    val lastIds = recent.firstOrNull()?.tickets?.maxByOrNull { it.ticket.timestamp }?.ticket?.drawIds.orEmpty()
    val pinned = recent.filter { it.draw.id in lastIds }.toMutableList()
    recent.forEach { if (pinned.size < 2 && it !in pinned) pinned.add(it) }
    return pinned + ordered.filterNot { draw -> pinned.any { it.draw.id == draw.id } }.mapNotNull { byId[it.id] }
}

internal data class NumberTicketSale(val ticket: Ticket, val totalAmount: Double, val totalPieces: Double)

internal data class StatsReport(
    val details: Map<String, List<NumberTicketSale>>,
    val money: Double,
    val prizes: Double,
) {
    val grid = details.mapValues { (_, tickets) -> tickets.sumOf { BigDecimal.valueOf(it.totalPieces) }.toDouble() }
    val pieces = grid.values.sumOf { BigDecimal.valueOf(it) }.toDouble()
    val rows = grid.map { (number, pieces) -> ExcessRow(number, pieces) }
        .sortedWith(compareByDescending<ExcessRow> { it.pieces }.thenBy { it.number })
}

/** La cuadrícula y su detalle usan exactamente las mismas jugadas (incluido el ticket partido). */
internal fun statsReport(tickets: List<BackedTicket>, filter: StatsFilter): StatsReport {
    val excess = filter == StatsFilter.EXCESS
    val details = linkedMapOf<String, MutableList<NumberTicketSale>>()
    var prizeTotal = 0.0
    var moneyTotal = 0.0
    for (row in tickets) {
        val chances = row.plays.filter { it.entry.type == GameType.CHANCE }
        if (chances.isEmpty()) continue
        val chanceOnly = chances.size == row.plays.size
        moneyTotal += when {
            excess -> toFixed2(chances.sumOf { it.excessSales })
            chanceOnly -> row.sales
            else -> toFixed2(chances.sumOf { it.sales })
        }
        prizeTotal += when {
            !excess && chanceOnly -> row.prize
            chanceOnly -> row.excessPrize
            excess -> toFixed2(toFixed2(chances.sumOf { it.customerPrize }) - toFixed2(chances.sumOf { it.prize }))
            else -> toFixed2(chances.sumOf { it.prize })
        }
        for ((number, plays) in chances.groupBy { it.entry.chanceCoverageNumber }) {
            val pieces = plays.sumOf { BigDecimal.valueOf(if (excess) it.excessPieces else it.pieces) }.toDouble()
            if (pieces <= 0.0) continue
            val sales = plays.sumOf { if (excess) it.excessSales else it.sales }
            details.getOrPut(number) { mutableListOf() }.add(NumberTicketSale(row.ticket, sales, pieces))
        }
    }
    return StatsReport(details, toFixed2(moneyTotal), toFixed2(prizeTotal))
}
