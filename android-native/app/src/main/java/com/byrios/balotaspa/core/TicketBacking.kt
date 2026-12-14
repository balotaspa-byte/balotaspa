package com.byrios.balotaspa.core

import java.time.LocalDate
import java.math.BigDecimal

internal data class BackedPlay(
    val entry: Entry,
    val pieces: Double,
    val sales: Double,
    val prize: Double,
    val customerPrize: Double,
) {
    val excessPieces: Double get() = (BigDecimal.valueOf(entry.pieces) - BigDecimal.valueOf(pieces)).toDouble()
    val excessSales: Double get() = toFixed2(entry.amount - sales)
}

internal data class BackedTicket(
    val ticket: Ticket,
    val draw: Draw,
    val day: Long,
    val plays: List<BackedPlay>,
    val sales: Double,
    val commission: Double,
) {
    val prize = toFixed2(plays.sumOf { it.prize })
    val customerPrize = toFixed2(plays.sumOf { it.customerPrize })
    val excessPrize = toFixed2(customerPrize - prize)
}

internal data class PrincipalTotals(val sales: Double, val prizes: Double, val commission: Double) {
    val utility: Double get() = toFixed2(sales - prizes - commission)
}

/** Global, cabeceras y comprobantes suman los mismos centavos de cada liquidación individual. */
internal fun List<BackedTicket>.principalTotals(): PrincipalTotals {
    val groups = groupBy { Triple(it.ticket.userId, it.draw.id, it.day) }.values
    return PrincipalTotals(
        toFixed2(groups.sumOf { group -> toFixed2(group.sumOf { it.sales }) }),
        toFixed2(groups.sumOf { group -> toFixed2(group.sumOf { it.prize }) }),
        toFixed2(groups.sumOf { group -> toFixed2(group.sumOf { it.commission }) }),
    )
}

/**
 * Vista de solo lectura. El cupo pertenece a (usuario, sorteo, fecha, número), no a un ticket.
 * La hora original, secuencia e ID dan el mismo reparto al recargar o consultar el archivo.
 */
internal fun allocateBacking(
    tickets: List<Ticket>,
    draws: List<Draw>,
    users: List<AppUser>,
    settings: AppSettings,
    occurrenceDay: Long? = null,
    useStoredPrizes: Boolean = false,
): List<BackedTicket> {
    val byDraw = draws.associateBy { it.id }
    val byUser = users.associateBy { it.id }
    val bySeller = users.filter { it.sellerId != null }.associateBy { it.sellerId }
    val used = mutableMapOf<Triple<String?, String, Long>, MutableMap<String, BigDecimal>>()
    val ordered = tickets.sortedWith(compareBy<Ticket>({ it.timestamp }, { it.sequenceNumber ?: Int.MAX_VALUE }, { it.id }))
    return buildList {
        for (ticket in ordered) {
            val owner = byUser[ticket.userId]
            val rate = ticket.commissionRateApplied ?: owner?.commission ?: bySeller[ticket.sellerId]?.commission ?: settings.commissionRate
            val day = occurrenceDay ?: ticket.drawDay ?: LocalDate.parse(getBusinessDate(ticket.timestamp)).toEpochDay()
            val groups = normalizeTicketDrawEntries(ticket).associateBy { it.drawId }
            for (id in ticket.drawIds.distinct()) {
                val draw = byDraw[id] ?: continue
                val group = groups[id]
                val cap = backingFor(owner, draw, day, settings)?.let(BigDecimal::valueOf)
                val counts = used.getOrPut(Triple(ticket.userId, id, day)) { mutableMapOf() }
                val plays = group?.entries.orEmpty().map { entry ->
                    val pieces = if (entry.type != GameType.CHANCE || cap == null || entry.pieces <= 0.0) entry.pieces else {
                        val number = entry.chanceCoverageNumber
                        val prior = counts[number] ?: BigDecimal.ZERO
                        val kept = BigDecimal.valueOf(entry.pieces).min((cap - prior).max(BigDecimal.ZERO))
                        counts[number] = prior + kept
                        kept.toDouble()
                    }
                    val fullPrize = if (useStoredPrizes) entry.prize ?: 0.0 else calculateEntryPrize(entry, draw, settings).prize
                    if (pieces == entry.pieces) BackedPlay(entry, pieces, entry.amount, fullPrize, fullPrize)
                    else {
                        val share = pieces / entry.pieces
                        BackedPlay(entry, pieces, toFixed2(entry.amount * share), fullPrize * share, fullPrize)
                    }
                }
                // Conserva también los subtotales de tickets antiguos sin jugadas de chance recortadas.
                val sales = if (plays.any { it.pieces < it.entry.pieces }) toFixed2(plays.sumOf { it.sales })
                    else group?.subtotal ?: calculateTicketSalesForDraw(ticket, id)
                add(BackedTicket(ticket, draw, day, plays, sales, sales * rate))
            }
        }
    }
}
