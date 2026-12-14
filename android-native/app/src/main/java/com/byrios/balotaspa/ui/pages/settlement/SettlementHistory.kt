package com.byrios.balotaspa.ui.pages.settlement

import com.byrios.balotaspa.core.ArchivedResults
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.SalesWindow
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.getBusinessDayStart
import com.byrios.balotaspa.core.getBusinessDateForTimestamp
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.core.toFixed2
import com.byrios.balotaspa.ui.pages.archives.ArchiveRecord
import com.byrios.balotaspa.ui.pages.archives.ArchiveScope
import com.byrios.balotaspa.ui.pages.archives.archiveCreateTicket
import com.byrios.balotaspa.ui.pages.archives.nextArchiveWindow
import com.byrios.balotaspa.ui.pages.archives.readArchivePeriod
import com.byrios.balotaspa.ui.pages.archives.readArchiveSales
import com.byrios.balotaspa.ui.pages.archives.readLegacyArchiveRecords
import com.byrios.balotaspa.ui.pages.archives.readWindowTickets
import java.time.LocalDate

internal data class SettlementHistory(
    val tickets: List<Ticket>,
    val draws: List<Draw>,
    val scheduledResults: List<ArchivedResults>? = null,
) {
    fun drawsForCoverage(current: List<Draw>): List<Draw> = draws.map { archived ->
        archived.copy(excessThreshold = archived.excessThreshold ?: current.firstOrNull { it.id == archived.id }?.excessThreshold)
    }
}

internal suspend fun readSettlementHistory(date: LocalDate, scope: ArchiveScope): SettlementHistory {
    val period = readArchivePeriod(date)
    val sales = readArchiveSales(date, scope, period)
    if (period != null) {
        return settlementHistory(date, scope, requireNotNull(sales.recordsByOwner).values.flatten(), emptyList())
            .copy(scheduledResults = period.archivedResults())
    }

    val records = sales.entries.flatMap { entry ->
        readLegacyArchiveRecords(entry, scope).also {
            require(it.size.toDouble() == entry.totals.totalTickets) { "Falta detalle de tickets en el archivo." }
        }
    }
    // Sin calendario puede haber tickets aún no archivados; el día comercial empieza a las 02:00 de Panamá.
    val window = SalesWindow(getBusinessDayStart(date), getBusinessDayStart(date.plusDays(1)))
    val legacy = readWindowTickets(window, scope).mapNotNull(window::include)
    val next = if (legacy.isNotEmpty() || records.any { it.ticketSnapshot.drawDay == null }) nextArchiveWindow(date) else null
    return settlementHistory(date, scope, records, legacy, next)
}

internal fun settlementHistory(
    date: LocalDate,
    scope: ArchiveScope,
    records: List<ArchiveRecord>,
    legacyTickets: List<Ticket>,
    next: SalesWindow? = null,
): SettlementHistory {
    val snapshots = linkedMapOf<String, Draw>()
    val tickets = linkedMapOf<String, Ticket>()
    val day = date.toEpochDay()
    for (record in records) {
        if (!scope.includes(record.userId) || record.businessDate != date.toString()) continue
        val ticket = archiveCreateTicket(record)
        if (ticket.drawDay != day) continue
        require(ticket.userId == null || ticket.userId == record.userId)
        tickets[ticket.id] = ticket.copy(userId = record.userId, drawDay = record.ticketSnapshot.drawDay)
        record.drawSnapshots.forEach { snapshots.putIfAbsent(it.id, it) }
    }
    for (ticket in legacyTickets) {
        if (scope.includes(ticket.userId) && ticket.drawDay == null && getBusinessDateForTimestamp(ticket.timestamp) == date.toString()) {
            tickets.putIfAbsent(ticket.id, ticket)
        }
    }
    // Los tickets sin drawDay adoptados al activar el calendario pertenecen al sorteo, no al día de venta.
    val selected = tickets.values.mapNotNull { original ->
        val groups = normalizeTicketDrawEntries(original)
        val adopted = original.drawDay == null && next?.include(original) != null
        if (adopted && groups.isNotEmpty() && groups.all { it.drawId == next?.drawId }) return@mapNotNull null
        require(groups.isNotEmpty() && groups.all { it.entries.isNotEmpty() }) { "Faltan jugadas para calcular la cobertura." }
        val known = groups.sumOf { group -> group.entries.sumOf { it.prize ?: 0.0 } }
        val total = original.totalPrize
        val complete = if (total == null || toFixed2(total) == toFixed2(known)) groups else {
            // Algunos tickets antiguos solo guardaron el premio total. Un único importe faltante se deduce sin estimar.
            require(total >= known && groups.sumOf { group -> group.entries.count { it.prize == null } } == 1) {
                "El premio del ticket no se puede identificar por jugada."
            }
            groups.map { group -> group.copy(entries = group.entries.map { entry ->
                if (entry.prize == null) entry.copy(prize = toFixed2(total - known)) else entry
            }) }
        }
        val kept = if (adopted) complete.filter { it.drawId != next?.drawId } else complete
        for (group in kept) snapshots.putIfAbsent(group.drawId, Draw(id = group.drawId, name = group.drawName))
        if (!adopted && complete === groups) original else original.copy(
            drawIds = kept.map { it.drawId }, drawNames = kept.map { it.drawName }, drawId = kept.first().drawId,
            entries = kept.flatMap { it.entries }, drawEntries = kept,
            total = if (adopted) toFixed2(kept.sumOf { it.subtotal }) else original.total,
            totalPrize = if (adopted) toFixed2(kept.sumOf { group -> group.entries.sumOf { it.prize ?: 0.0 } }) else total,
        )
    }
    return SettlementHistory(selected, snapshots.values.toList())
}
