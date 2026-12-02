package com.byrios.balotaspa.ui.pages.stats

import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.ExcessRow
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.calculateEntryPrize
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.core.calculateTicketSalesForDraw
import com.byrios.balotaspa.core.getEntriesForDraw
import com.byrios.balotaspa.core.getNearestOpenDrawId
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.piecesWithoutExcess
import com.byrios.balotaspa.core.sortDrawsByActivity
import com.byrios.balotaspa.core.toFixed2

internal data class StatsActiveDraw(val draw: Draw, val tickets: List<Ticket>)

internal fun statsDrawsForReport(draws: List<Draw>, tickets: List<Ticket>, nowMinutes: Int, isGlobal: Boolean): List<StatsActiveDraw> {
    val active = draws.mapNotNull { draw ->
        val drawTickets = tickets.filter { draw.id in it.drawIds }
        val soldAmount = toFixed2(drawTickets.sumOf { calculateTicketSalesForDraw(it, draw.id) })
        if (soldAmount > 0 || (!isGlobal && draw.isActive)) StatsActiveDraw(draw, drawTickets) else null
    }
    val byDrawId = active.associateBy { it.draw.id }
    val ordered = sortDrawsByActivity(
        active.map { it.draw },
        nowMinutes,
        getNearestOpenDrawId(draws.filter { it.isActive }, nowMinutes),
    ).mapNotNull { byDrawId[it.id] }
    fun lastActivity(item: StatsActiveDraw): Long = item.tickets.maxOfOrNull { it.timestamp }?.coerceAtLeast(0L) ?: 0L
    val byRecent = active.sortedByDescending { lastActivity(it) }
    val latestTicket = byRecent.firstOrNull()?.tickets?.maxByOrNull { it.timestamp }
    val latestIds = latestTicket?.drawIds?.toSet() ?: emptySet()
    val pinned = byRecent.filter { it.draw.id in latestIds }.toMutableList()
    byRecent.forEach { item -> if (pinned.size < 2 && item !in pinned) pinned.add(item) }
    val pinnedIds = pinned.map { it.draw.id }.toSet()
    return pinned + ordered.filter { it.draw.id !in pinnedIds }
}

/** Aggregated PALÉ / BILLETE combination (web `combinationsMap` entry with `quantity`). */
internal data class StatsCombination(
    val type: GameType,
    val number: String,
    val amount: Double,
    val pieces: Double,
    val quantity: Double,
    val prize: Double?,
)

internal data class StatsDrawData(
    val totalSoldMoney: Double,
    val totalFractions: Double,
    val totalPrizes: Double,
    val salesChance: Double,
    val salesBillete: Double,
    val salesPale: Double,
    val salesByNumber: Map<String, Double>,
    /** Dinero de chance por número (suma de los importes de sus jugadas). */
    val chanceAmountByNumber: Map<String, Double>,
    /** Premio de chance por número; vacío mientras el sorteo no tiene resultados completos. */
    val chancePrizeByNumber: Map<String, Double>,
    val combinations: List<StatsCombination>,
    val chanceRows: List<ExcessRow>,
    val isLoss: Boolean,
    val isWinnerDraw: Boolean,
)

internal fun statsSortRows(rows: List<ExcessRow>): List<ExcessRow> =
    rows.sortedWith { a, b ->
        val byPieces = b.pieces.compareTo(a.pieces)
        if (byPieces != 0) byPieces else a.number.compareTo(b.number)
    }

/** Port of the `stats` useMemo in StatsDrawCard.tsx. */
internal fun statsComputeDrawData(draw: Draw, tickets: List<Ticket>, settings: AppSettings): StatsDrawData {
    val drawTickets = tickets.filter { draw.id in it.drawIds }
    val totalSoldMoney = drawTickets.sumOf { calculateTicketSalesForDraw(it, draw.id) }
    val totalFractions = drawTickets.sumOf { ticket ->
        getEntriesForDraw(ticket, draw.id).sumOf { if (it.type == GameType.CHANCE) it.pieces else 0.0 }
    }
    val hasResults = hasCompleteDrawResults(draw)
    var totalPrizes = 0.0
    if (hasResults) {
        drawTickets.forEach { totalPrizes += calculateTicketPayoutForDraw(it, draw, settings) }
    }

    val salesByNumber = LinkedHashMap<String, Double>()
    val amountByNumber = LinkedHashMap<String, Double>()
    val prizeByNumber = LinkedHashMap<String, Double>()
    val combinations = LinkedHashMap<String, StatsCombination>()
    var salesChance = 0.0
    var salesBillete = 0.0
    var salesPale = 0.0

    drawTickets.forEach { ticket ->
        getEntriesForDraw(ticket, draw.id).forEach { e ->
            val amount = e.amount
            val pieces = e.pieces
            when (e.type) {
                GameType.CHANCE -> {
                    salesChance += amount
                    val num = if (e.number.length == 4) e.number.takeLast(2) else e.number
                    salesByNumber[num] = (salesByNumber[num] ?: 0.0) + pieces
                    amountByNumber[num] = (amountByNumber[num] ?: 0.0) + amount
                    if (hasResults) {
                        val prize = calculateEntryPrize(e, draw, settings).prize
                        if (prize > 0) prizeByNumber[num] = (prizeByNumber[num] ?: 0.0) + prize
                    }
                }
                else -> {
                    if (e.type == GameType.PALE) salesPale += amount else salesBillete += amount
                    val key = "${e.type.wire}-${e.number}"
                    val existing = combinations[key]
                    combinations[key] = if (existing != null) {
                        existing.copy(
                            amount = toFixed2(existing.amount + amount),
                            quantity = existing.quantity + pieces,
                            prize = if (e.prize != null && e.prize != 0.0) (existing.prize ?: 0.0) + e.prize else existing.prize,
                        )
                    } else {
                        StatsCombination(e.type, e.number, amount, pieces, pieces, e.prize)
                    }
                }
            }
        }
    }

    val sortedCombinations = combinations.values.sortedWith { a, b ->
        val aGroup = if (a.type == GameType.PALE) 0 else 1
        val bGroup = if (b.type == GameType.PALE) 0 else 1
        if (aGroup != bGroup) aGroup - bGroup else b.amount.compareTo(a.amount)
    }
    val chanceRows = statsSortRows(salesByNumber.map { (number, pieces) -> ExcessRow(number, pieces) })
    val isLoss = totalPrizes > totalSoldMoney
    val isWinnerDraw = hasResults && totalPrizes > 0 && !isLoss

    return StatsDrawData(
        totalSoldMoney = totalSoldMoney,
        totalFractions = totalFractions,
        totalPrizes = totalPrizes,
        salesChance = salesChance,
        salesBillete = salesBillete,
        salesPale = salesPale,
        salesByNumber = salesByNumber,
        chanceAmountByNumber = amountByNumber,
        chancePrizeByNumber = prizeByNumber,
        combinations = sortedCombinations,
        chanceRows = chanceRows,
        isLoss = isLoss,
        isWinnerDraw = isWinnerDraw,
    )
}

/**
 * Reporte sin excedentes: cada número de chance cuenta hasta [threshold] y su venta y sus premios bajan en la
 * misma proporción. Palés y billetes no se tocan. Sin umbral válido devuelve [data] tal cual.
 */
internal fun statsWithoutExcess(data: StatsDrawData, threshold: Double?, hasResults: Boolean): StatsDrawData {
    if (threshold == null || !threshold.isFinite() || threshold < 0) return data

    val keptSales = LinkedHashMap<String, Double>()
    val keptAmounts = LinkedHashMap<String, Double>()
    val keptPrizes = LinkedHashMap<String, Double>()
    var keptChanceMoney = 0.0
    var removedPrizes = 0.0
    data.salesByNumber.forEach { (number, pieces) ->
        val kept = piecesWithoutExcess(pieces, threshold)
        val factor = if (pieces <= 0.0 || kept >= pieces) 1.0 else kept / pieces
        val amount = (data.chanceAmountByNumber[number] ?: 0.0) * factor
        val prize = (data.chancePrizeByNumber[number] ?: 0.0) * factor
        keptChanceMoney += amount
        removedPrizes += (data.chancePrizeByNumber[number] ?: 0.0) - prize
        if (kept > 0) {
            keptSales[number] = kept
            keptAmounts[number] = amount
            if (prize > 0) keptPrizes[number] = prize
        }
    }

    val totalSoldMoney = toFixed2(data.totalSoldMoney - data.salesChance + keptChanceMoney)
    val totalPrizes = toFixed2(data.totalPrizes - removedPrizes)
    val isLoss = totalPrizes > totalSoldMoney
    return data.copy(
        totalSoldMoney = totalSoldMoney,
        totalFractions = keptSales.values.sum(),
        totalPrizes = totalPrizes,
        salesChance = toFixed2(keptChanceMoney),
        salesByNumber = keptSales,
        chanceAmountByNumber = keptAmounts,
        chancePrizeByNumber = keptPrizes,
        chanceRows = statsSortRows(keptSales.map { (number, pieces) -> ExcessRow(number, pieces) }),
        isLoss = isLoss,
        isWinnerDraw = hasResults && totalPrizes > 0 && !isLoss,
    )
}
