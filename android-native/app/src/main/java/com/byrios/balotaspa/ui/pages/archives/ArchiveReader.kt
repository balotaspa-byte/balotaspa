package com.byrios.balotaspa.ui.pages.archives

import com.byrios.balotaspa.core.ArchivedResults
import com.byrios.balotaspa.core.RESULTS_ARCHIVE_COLLECTION
import com.byrios.balotaspa.core.SalesWindow
import com.byrios.balotaspa.core.ServerTime
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.archivedResultsFromMap
import com.byrios.balotaspa.core.panamaDay
import com.byrios.balotaspa.core.ticketFromMap
import com.byrios.balotaspa.core.toBusinessMinutes
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.time.LocalDate
import kotlinx.coroutines.tasks.await

private val db get() = FirebaseFirestore.getInstance()

internal suspend fun readArchivePeriod(date: LocalDate): ArchivePeriod? {
    require(date.toEpochDay() < panamaDay())
    val doc = db.collection("drawPeriods").document(date.toEpochDay().toString()).get(Source.SERVER).await()
    if (!doc.exists()) return null
    return archivePeriodFromMap(date, requireNotNull(doc.data))
}

internal suspend fun nextArchiveWindow(date: LocalDate): SalesWindow? {
    val doc = db.collection("drawPeriods").whereGreaterThan("drawDay", date.toEpochDay())
        .orderBy("drawDay").limit(1).get(Source.SERVER).await().documents.firstOrNull() ?: return null
    return archivePeriodFromMap(LocalDate.ofEpochDay(requireNotNull(doc.getLong("drawDay"))), requireNotNull(doc.data)).window
}

private fun Query.forScope(scope: ArchiveScope): Query = scope.owner?.let { whereEqualTo("userId", it) } ?: this

internal suspend fun readWindowTickets(window: SalesWindow, scope: ArchiveScope): List<Ticket> =
    db.collection("tickets").forScope(scope)
        .whereGreaterThanOrEqualTo("timestamp", window.start)
        .whereLessThan("timestamp", window.end)
        .orderBy("timestamp", Query.Direction.DESCENDING)
        .get(Source.SERVER).await().documents.map { doc ->
            val data = requireNotNull(doc.data)
            require(data["drawDay"] == null || data["drawDay"] is Long)
            requireNotNull(ticketFromMap(doc.id, data))
        }

internal suspend fun readArchiveSales(date: LocalDate, scope: ArchiveScope, period: ArchivePeriod?): ArchiveSales {
    if (period != null) {
        require(ServerTime.now() >= period.window.end && period.date == date)
        // A drawDay equality query misses legacy documents where the field does not exist.
        // Scope and bound the read on the server, then apply the same draw/day membership as live sales.
        return scheduledArchiveSales(period, scope, readWindowTickets(period.window, scope))
    }
    val entries = db.collection("archivesDaily").forScope(scope).whereEqualTo("businessDate", date.toString())
        .get(Source.SERVER).await().documents.map(::archiveDayFromSnapshot)
        .filter { scope.includes(it.userId) && it.businessDate == date.toString() }
        .sortedWith(compareBy<ArchiveDayEntry> { it.userName }.thenBy { it.userId })
    return ArchiveSales(entries)
}

internal suspend fun readLegacyArchiveRecords(entry: ArchiveDayEntry, scope: ArchiveScope): List<ArchiveRecord> {
    require(scope.includes(entry.userId))
    return db.collection("archiveRecords")
        .whereEqualTo("userId", scope.owner ?: entry.userId)
        .whereEqualTo("businessDate", entry.businessDate)
        .get(Source.SERVER).await().documents.mapNotNull(::archiveRecordFromSnapshot)
        .filter {
            it.userId == entry.userId && it.businessDate == entry.businessDate &&
                (it.ticketSnapshot.userId == null || it.ticketSnapshot.userId == it.userId)
        }
        .sortedByDescending { it.timestamp }
        .distinctBy { it.ticketId }
}

internal suspend fun readLegacyArchiveResults(date: LocalDate): List<ArchivedResults> =
    db.collection(RESULTS_ARCHIVE_COLLECTION).whereEqualTo("businessDate", date.toString())
        .get(Source.SERVER).await().documents.mapNotNull { archivedResultsFromMap(it.data.orEmpty()) }
        .sortedBy { it.drawTimeSort?.let(::toBusinessMinutes) ?: Int.MAX_VALUE }
