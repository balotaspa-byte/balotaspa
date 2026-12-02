package com.byrios.balotaspa.ui.pages.archives

import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.ArchivedResults
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.SalesWindow
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.asMap
import com.byrios.balotaspa.core.drawFromMap
import com.byrios.balotaspa.core.mergeGeneral
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.core.panamaMidnight
import com.byrios.balotaspa.core.recalculateTicketPrizes
import com.byrios.balotaspa.core.toFixed2
import java.time.LocalDate

internal class ArchiveScope(user: AppUser, selectedUserId: String) {
    init {
        require(user.id.isNotBlank() && user.status == "active")
    }

    val owner: String? = if (user.role == UserRole.CEO) selectedUserId.takeUnless { it == "all" } else user.id

    fun includes(userId: String?): Boolean = !userId.isNullOrBlank() && (owner == null || userId == owner)
}

internal data class ArchivePeriod(
    val date: LocalDate,
    val draw: Draw,
    val window: SalesWindow,
    val prizeSettings: AppSettings?,
) {
    fun archivedResults(): List<ArchivedResults> = draw.results.orEmpty().takeIf { it.isNotEmpty() }?.let {
        listOf(ArchivedResults(date.toString(), draw.id, draw.name, draw.drawTime, null, it, null))
    }.orEmpty()
}

internal fun archivePeriodFromMap(date: LocalDate, data: Map<String, Any?>): ArchivePeriod {
    val day = date.toEpochDay()
    val id = requireNotNull((data["drawId"] as? String)?.takeIf { it.isNotBlank() })
    val start = requireNotNull(data["startAt"] as? Long)
    val end = requireNotNull(data["endAt"] as? Long)
    require(data["drawDay"] == day && end == panamaMidnight(day + 1) && start < end)
    val results = (data["results"] as? List<*>)?.map { requireNotNull(it as? String) }.orEmpty()
    val snapshot = asMap(data["drawSnapshot"])?.let { drawFromMap(id, it) }
    val base = snapshot ?: Draw(id = id, digitsMode = results.firstOrNull()?.length?.takeIf { it > 0 } ?: 2)
    val draw = base.copy(
        name = (data["drawName"] as? String).orEmpty().ifBlank { base.name.ifBlank { "Sorteo" } },
        drawTime = (data["drawTime"] as? String).orEmpty().ifBlank { base.drawTime },
        results = results,
    )
    val prices = if (snapshot != null) asMap(data["prizeSettings"])?.let { AppSettings().mergeGeneral(it) } else null
    return ArchivePeriod(date, draw, SalesWindow(start, end, id, day), prices)
}

internal data class ArchiveSales(
    val entries: List<ArchiveDayEntry>,
    /** Null only for legacy summaries; their details live in archiveRecords. */
    val recordsByOwner: Map<String, List<ArchiveRecord>>? = null,
)

internal fun scheduledArchiveSales(period: ArchivePeriod, scope: ArchiveScope, tickets: List<Ticket>): ArchiveSales {
    val draw = period.draw
    val date = period.date.toString()
    val drawMap = mapOf(draw.id to draw)
    val records = tickets.asSequence()
        .filter { scope.includes(it.userId) }
        .mapNotNull(period.window::include)
        .mapNotNull { ticket ->
            val groups = normalizeTicketDrawEntries(ticket)
            val group = groups.singleOrNull { it.drawId == draw.id } ?: return@mapNotNull null
            // Legacy multi-draw tickets contribute only this draw's plays and share of the stored commission.
            val single = groups.size == 1
            val sales = if (single) ticket.total else group.subtotal
            val commission = when {
                single -> ticket.commission
                ticket.total > 0 -> toFixed2(ticket.commission * sales / ticket.total)
                else -> 0.0
            }
            val prize = ticket.totalPrize?.takeIf { single } ?: group.entries.sumOf { it.prize ?: 0.0 }
            val archivedGroup = group.copy(drawName = draw.name, subtotal = sales)
            val snapshot = ticket.copy(
                drawId = draw.id, drawIds = listOf(draw.id), drawNames = listOf(draw.name),
                drawEntries = listOf(archivedGroup), entries = archivedGroup.entries,
                total = sales, commission = commission, totalPrize = prize,
                isWinner = if (single) ticket.isWinner ?: (prize > 0) else prize > 0,
            )
            // Results and prize settings are committed together, even if the subsequent ticket updates were interrupted.
            val settled = period.prizeSettings?.let { recalculateTicketPrizes(snapshot, drawMap, it) } ?: snapshot
            ArchiveRecord(
                id = ticket.id, businessDate = date, userId = requireNotNull(ticket.userId),
                userName = ticket.sellerName.ifBlank { ticket.sellerId?.ifBlank { null } ?: "Usuario" },
                ticketId = ticket.id, sellerId = ticket.sellerId, timestamp = ticket.timestamp,
                ticketSnapshot = settled, drawEntries = requireNotNull(settled.drawEntries), drawSnapshots = listOf(draw),
            )
        }
        .distinctBy { it.ticketId }
        .sortedWith(compareByDescending<ArchiveRecord> { it.timestamp }.thenBy { it.ticketId })
        .groupBy { it.userId }
    val entries = records.map { (userId, owned) ->
        val sales = toFixed2(owned.sumOf { it.ticketSnapshot.total })
        val commission = toFixed2(owned.sumOf { it.ticketSnapshot.commission })
        val prizes = toFixed2(owned.sumOf { it.ticketSnapshot.totalPrize ?: 0.0 })
        val count = owned.size.toDouble()
        ArchiveDayEntry(
            id = "${date}_$userId", businessDate = date, userId = userId,
            userName = owned.first().userName, sellerId = owned.first().sellerId,
            draws = listOf(ArchiveDrawEntry(draw.id, draw.name, sales, commission, prizes, count, draw.results.orEmpty())),
            totals = ArchiveDayTotals(sales, commission, prizes, toFixed2(sales - commission - prizes), count),
        )
    }.sortedWith(compareBy<ArchiveDayEntry> { it.userName }.thenBy { it.userId })
    return ArchiveSales(entries, records)
}
