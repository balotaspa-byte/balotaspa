package com.byrios.balotaspa.ui.pages.stats

import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.ExcessRow
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.calculateEntryPrize
import com.byrios.balotaspa.core.calculateExcess
import com.byrios.balotaspa.core.chanceCoverageNumber
import com.byrios.balotaspa.core.coveredChanceShare
import com.byrios.balotaspa.core.getEntriesForDraw
import com.byrios.balotaspa.core.getNearestOpenDrawId
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.piecesWithoutExcess
import com.byrios.balotaspa.core.sortDrawsByActivity
import com.byrios.balotaspa.core.toFixed2

internal data class StatsActiveDraw(val draw: Draw, val tickets: List<Ticket>)

/** Dinero que una venta aporta al reporte del sorteo [drawId]: solo cuentan las jugadas de chance. */
private fun chanceAmountForDraw(ticket: Ticket, drawId: String): Double =
    getEntriesForDraw(ticket, drawId).sumOf { if (it.type == GameType.CHANCE) it.amount else 0.0 }

internal fun statsDrawsForReport(draws: List<Draw>, tickets: List<Ticket>, nowMinutes: Int, isGlobal: Boolean): List<StatsActiveDraw> {
    val active = draws.mapNotNull { draw ->
        val drawTickets = tickets.filter { draw.id in it.drawIds }
        val soldAmount = toFixed2(drawTickets.sumOf { chanceAmountForDraw(it, draw.id) })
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

/** Cifras de chances de un sorteo; palés y billetes ya no se venden y no entran en Reportes. */
internal data class StatsDrawData(
    val totalSoldMoney: Double,
    val totalFractions: Double,
    val totalPrizes: Double,
    val salesByNumber: Map<String, Double>,
    /** Dinero de chance por número (suma de los importes de sus jugadas). */
    val chanceAmountByNumber: Map<String, Double>,
    /** Premio de chance por número; vacío mientras el sorteo no tiene resultados completos. */
    val chancePrizeByNumber: Map<String, Double>,
    val chanceRows: List<ExcessRow>,
    val isLoss: Boolean,
    val isWinnerDraw: Boolean,
)

/** Un sorteo visto de tres maneras: todo lo vendido, sin excedentes y solo el excedente. */
internal data class StatsReport(
    val total: StatsDrawData,
    /** Cada número cuenta hasta el umbral de su vendedor. */
    val net: StatsDrawData,
    /** Piezas por encima del umbral de cada vendedor, sumadas por número y sin descontar cortes. */
    val excess: Map<String, Double>,
)

internal fun statsSortRows(rows: List<ExcessRow>): List<ExcessRow> =
    rows.sortedWith { a, b ->
        val byPieces = b.pieces.compareTo(a.pieces)
        if (byPieces != 0) byPieces else a.number.compareTo(b.number)
    }

private fun statsData(
    sales: Map<String, Double>,
    amounts: Map<String, Double>,
    prizes: Map<String, Double>,
    hasResults: Boolean,
    money: Double = toFixed2(amounts.values.sum()),
    totalPrizes: Double = toFixed2(prizes.values.sum()),
): StatsDrawData {
    val isLoss = totalPrizes > money
    return StatsDrawData(
        totalSoldMoney = money,
        totalFractions = sales.values.sum(),
        totalPrizes = totalPrizes,
        salesByNumber = sales,
        chanceAmountByNumber = amounts,
        chancePrizeByNumber = prizes,
        chanceRows = statsSortRows(sales.map { (number, pieces) -> ExcessRow(number, pieces) }),
        isLoss = isLoss,
        isWinnerDraw = hasResults && totalPrizes > 0 && !isLoss,
    )
}

/** Port of the `stats` useMemo in StatsDrawCard.tsx, limited to chances. */
internal fun statsComputeDrawData(draw: Draw, tickets: List<Ticket>, settings: AppSettings): StatsDrawData {
    val hasResults = hasCompleteDrawResults(draw)
    val salesByNumber = LinkedHashMap<String, Double>()
    val amountByNumber = LinkedHashMap<String, Double>()
    val prizeByNumber = LinkedHashMap<String, Double>()

    tickets.filter { draw.id in it.drawIds }.forEach { ticket ->
        getEntriesForDraw(ticket, draw.id).forEach { e ->
            if (e.type != GameType.CHANCE) return@forEach
            val num = e.chanceCoverageNumber
            salesByNumber[num] = (salesByNumber[num] ?: 0.0) + e.pieces
            amountByNumber[num] = (amountByNumber[num] ?: 0.0) + e.amount
            if (hasResults) {
                val prize = calculateEntryPrize(e, draw, settings).prize
                if (prize > 0) prizeByNumber[num] = (prizeByNumber[num] ?: 0.0) + prize
            }
        }
    }
    return statsData(salesByNumber, amountByNumber, prizeByNumber, hasResults)
}

/** Une los cálculos de varios vendedores en uno. */
internal fun statsMerge(parts: List<StatsDrawData>, hasResults: Boolean): StatsDrawData {
    val sales = LinkedHashMap<String, Double>()
    val amounts = LinkedHashMap<String, Double>()
    val prizes = LinkedHashMap<String, Double>()
    fun add(into: MutableMap<String, Double>, from: Map<String, Double>) =
        from.forEach { (number, value) -> into[number] = (into[number] ?: 0.0) + value }
    parts.forEach { part ->
        add(sales, part.salesByNumber)
        add(amounts, part.chanceAmountByNumber)
        add(prizes, part.chancePrizeByNumber)
    }
    return statsData(
        sales, amounts, prizes, hasResults,
        money = toFixed2(parts.sumOf { it.totalSoldMoney }),
        totalPrizes = toFixed2(parts.sumOf { it.totalPrizes }),
    )
}

/**
 * Reporte sin excedentes: cada número de chance cuenta hasta [threshold] y su venta y sus premios bajan en la
 * misma proporción. Sin umbral válido devuelve [data] tal cual.
 */
internal fun statsWithoutExcess(data: StatsDrawData, threshold: Double?, hasResults: Boolean): StatsDrawData {
    if (threshold == null || !threshold.isFinite() || threshold < 0) return data

    val sales = LinkedHashMap<String, Double>()
    val amounts = LinkedHashMap<String, Double>()
    val prizes = LinkedHashMap<String, Double>()
    data.salesByNumber.forEach { (number, pieces) ->
        val kept = piecesWithoutExcess(pieces, threshold)
        if (kept <= 0) return@forEach
        val factor = coveredChanceShare(pieces, threshold)
        sales[number] = kept
        amounts[number] = (data.chanceAmountByNumber[number] ?: 0.0) * factor
        val prize = (data.chancePrizeByNumber[number] ?: 0.0) * factor
        if (prize > 0) prizes[number] = prize
    }
    return statsData(sales, amounts, prizes, hasResults)
}

/**
 * Total, sin excedentes y excedente de un sorteo. Cada vendedor se mide con su propio umbral (el suyo o, si no
 * tiene, el del sorteo): en el reporte global se suma a cada uno hasta su límite, y lo que pasa de él es excedente.
 */
internal fun statsComputeReport(draw: Draw, tickets: List<Ticket>, settings: AppSettings, scope: StatsScope): StatsReport {
    val hasResults = hasCompleteDrawResults(draw)
    val drawTickets = tickets.filter { draw.id in it.drawIds }
    val sellers: Map<String?, List<Ticket>> =
        if (scope.isGlobal) drawTickets.groupBy { it.userId } else mapOf(scope.userId to drawTickets)

    val gross = ArrayList<StatsDrawData>()
    val net = ArrayList<StatsDrawData>()
    val excess = LinkedHashMap<String, Double>()
    sellers.forEach { (sellerId, sellerTickets) ->
        val sellerGross = statsComputeDrawData(draw, sellerTickets, settings)
        val threshold = scope.thresholdFor(draw, sellerId)
        gross += sellerGross
        net += statsWithoutExcess(sellerGross, threshold, hasResults)
        calculateExcess(sellerGross.salesByNumber, threshold).forEach { (number, pieces) ->
            excess[number] = (excess[number] ?: 0.0) + pieces
        }
    }
    return StatsReport(
        total = statsMerge(gross, hasResults),
        net = statsMerge(net, hasResults),
        excess = excess.mapValues { toFixed2(it.value) },
    )
}
