package com.byrios.balotaspa.ui.pages.archives

import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.DrawEntryGroup
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.drawEntryGroupFromMap
import com.byrios.balotaspa.core.drawFromMap
import com.byrios.balotaspa.core.millisOf
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.core.ticketFromMap
import com.byrios.balotaspa.core.toFixed2
import com.google.firebase.firestore.DocumentSnapshot
import java.time.LocalDate

internal data class ArchiveDayTotals(
    val totalSales: Double,
    val totalCommission: Double,
    val totalPrizes: Double,
    val totalUtility: Double,
    val totalTickets: Double,
)

internal data class ArchiveDrawEntry(
    val id: String,
    val drawName: String,
    val totalSales: Double,
    val totalCommission: Double,
    val totalPrizes: Double,
    val totalTickets: Double,
    val results: List<String>,
)

internal data class ArchiveDayEntry(
    val id: String,
    val businessDate: String,
    val userId: String,
    val userName: String,
    val sellerId: String?,
    val draws: List<ArchiveDrawEntry>,
    val totals: ArchiveDayTotals,
)

internal data class ArchiveRecord(
    val id: String,
    val businessDate: String,
    val userId: String,
    val userName: String,
    val ticketId: String,
    val sellerId: String?,
    val timestamp: Long,
    val ticketSnapshot: Ticket,
    val drawEntries: List<DrawEntryGroup>,
    val drawSnapshots: List<Draw>,
)

/** `Number(value)` + `Number.isFinite` guard (web safeNumber). */
internal fun archiveSafeNumber(value: Any?): Double {
    val num = when (value) {
        null -> 0.0
        is Number -> value.toDouble()
        is Boolean -> if (value) 1.0 else 0.0
        is String -> if (value.isBlank()) 0.0 else value.trim().toDoubleOrNull() ?: Double.NaN
        else -> Double.NaN
    }
    return if (num.isFinite()) num else 0.0
}

/** JS truthiness for values read from Firestore. */
private fun archiveTruthy(value: Any?): Boolean = when (value) {
    null -> false
    is Boolean -> value
    is Number -> value.toDouble().let { it != 0.0 && !it.isNaN() }
    is String -> value.isNotEmpty()
    else -> true
}

private fun archiveJsString(value: Any?): String = when (value) {
    is Double -> if (value == Math.rint(value) && value.isFinite()) value.toLong().toString() else value.toString()
    else -> value.toString()
}

@Suppress("UNCHECKED_CAST")
private fun archiveMap(value: Any?): Map<String, Any?>? = value as? Map<String, Any?>

internal fun archiveDayFromSnapshot(doc: DocumentSnapshot): ArchiveDayEntry {
    val raw: Map<String, Any?> = doc.data ?: emptyMap()
    val totalsRaw = archiveMap(raw["totals"]) ?: emptyMap()
    val totalSales = archiveSafeNumber(totalsRaw["totalSales"])
    val totalCommission = archiveSafeNumber(totalsRaw["totalCommission"])
    val totalPrizes = archiveSafeNumber(totalsRaw["totalPrizes"])
    val fallbackUtility = totalSales - totalCommission - totalPrizes
    val utilityRaw = totalsRaw["totalUtility"]
    val draws = (raw["draws"] as? List<*>)?.map { item ->
        val draw = archiveMap(item) ?: emptyMap()
        ArchiveDrawEntry(
            id = when {
                archiveTruthy(draw["drawId"]) -> archiveJsString(draw["drawId"])
                archiveTruthy(draw["id"]) -> archiveJsString(draw["id"])
                else -> ""
            },
            drawName = when {
                archiveTruthy(draw["drawName"]) -> archiveJsString(draw["drawName"])
                archiveTruthy(draw["name"]) -> archiveJsString(draw["name"])
                else -> "Sorteo"
            },
            totalSales = archiveSafeNumber(draw["totalSales"]),
            totalCommission = archiveSafeNumber(draw["totalCommission"]),
            totalPrizes = archiveSafeNumber(draw["totalPrizes"]),
            totalTickets = archiveSafeNumber(draw["totalTickets"]),
            results = (draw["results"] as? List<*>)?.map { it?.let(::archiveJsString) ?: "" } ?: emptyList(),
        )
    } ?: emptyList()
    return ArchiveDayEntry(
        id = doc.id,
        businessDate = (raw["businessDate"] as? String)?.takeIf { it.isNotEmpty() } ?: doc.id,
        userId = if (archiveTruthy(raw["userId"])) archiveJsString(raw["userId"]) else "",
        userName = if (archiveTruthy(raw["userName"])) archiveJsString(raw["userName"]) else "Usuario",
        sellerId = if (archiveTruthy(raw["sellerId"])) archiveJsString(raw["sellerId"]) else null,
        draws = draws,
        totals = ArchiveDayTotals(
            totalSales = totalSales,
            totalCommission = totalCommission,
            totalPrizes = totalPrizes,
            totalUtility = toFixed2(archiveSafeNumber(if (archiveTruthy(utilityRaw)) utilityRaw else fallbackUtility)),
            totalTickets = archiveSafeNumber(totalsRaw["totalTickets"]),
        ),
    )
}

internal fun archiveRecordFromSnapshot(doc: DocumentSnapshot): ArchiveRecord? {
    val raw: Map<String, Any?> = doc.data ?: return null
    val id = (raw["id"] as? String) ?: doc.id
    val ticketId = (raw["ticketId"] as? String) ?: ""
    val timestamp = millisOf(raw["timestamp"]) ?: 0L
    val snapshotRaw = archiveMap(raw["ticketSnapshot"]) ?: emptyMap()
    // The archived snapshot may omit the timestamp; fall back to the record's own timestamp.
    val snapshotData = if (millisOf(snapshotRaw["timestamp"]) == null) snapshotRaw + ("timestamp" to timestamp) else snapshotRaw
    val ticketSnapshot = ticketFromMap((snapshotRaw["id"] as? String) ?: ticketId, snapshotData)
        ?: Ticket(id = ticketId, timestamp = timestamp)
    val drawEntries = (raw["drawEntries"] as? List<*>)?.mapNotNull { item -> archiveMap(item)?.let(::drawEntryGroupFromMap) }
        ?: emptyList()
    val drawSnapshots = (raw["drawSnapshots"] as? List<*>)?.mapNotNull { item ->
        archiveMap(item)?.let { map -> drawFromMap((map["id"] as? String) ?: "", map) }
    } ?: emptyList()
    return ArchiveRecord(
        id = id,
        businessDate = (raw["businessDate"] as? String) ?: "",
        userId = (raw["userId"] as? String) ?: "",
        userName = (raw["userName"] as? String) ?: "",
        ticketId = ticketId,
        sellerId = raw["sellerId"] as? String,
        timestamp = timestamp,
        ticketSnapshot = ticketSnapshot,
        drawEntries = drawEntries,
        drawSnapshots = drawSnapshots,
    )
}

/** Port of createArchivedTicket in ArchivePage.tsx. */
internal fun archiveCreateTicket(record: ArchiveRecord): Ticket {
    val ticket = record.ticketSnapshot
    val groups = record.drawEntries.ifEmpty { normalizeTicketDrawEntries(ticket) }
    return ticket.copy(
        id = record.ticketId,
        drawDay = ticket.drawDay ?: runCatching { LocalDate.parse(record.businessDate).toEpochDay() }.getOrNull(),
        drawIds = groups.map { it.drawId },
        drawNames = groups.map { it.drawName },
        drawId = groups.firstOrNull()?.drawId ?: ticket.drawIds.firstOrNull(),
        drawEntries = groups,
        entries = groups.flatMap { it.entries },
    )
}
