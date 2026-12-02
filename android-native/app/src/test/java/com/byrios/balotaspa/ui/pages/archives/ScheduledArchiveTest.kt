package com.byrios.balotaspa.ui.pages.archives

import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.DrawEntryGroup
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.panamaMidnight
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ScheduledArchiveTest {
    private val date = LocalDate.of(2026, 12, 4)
    private val day = date.toEpochDay()
    private val start = panamaMidnight(day - 3)
    private val end = panamaMidnight(day + 1)
    private val results = listOf("12", "34", "56")
    private val metadata = mapOf(
        "drawDay" to day, "startAt" to start, "endAt" to end, "drawId" to "d",
        "drawName" to "Viernes", "drawTime" to "14:00", "results" to results,
    )
    private val period = archivePeriodFromMap(date, metadata)
    private val seller = AppUser("ana", "Ana", "ana", role = UserRole.VENDEDOR)
    private val admin = seller.copy(id = "admin", role = UserRole.CEO)

    private fun ticket(id: String) = Ticket(
        id = id, userId = seller.id, sellerName = seller.name, timestamp = start,
        drawId = "d", drawIds = listOf("d"), drawDay = day,
        entries = listOf(Entry("12", 10.0, 10.0, GameType.CHANCE)),
        total = 10.0, commission = 1.25, commissionRateApplied = 0.30,
        totalPrize = 25.0, isPaid = true,
    )

    @Test
    fun sellerGetsEachInWindowTicketOnceAndSharesItsStoredValues() {
        val own = ticket("own")
        val legacy = ticket("legacy").copy(drawDay = null, timestamp = end - 1, totalPrize = 0.0)
        val tickets = listOf(
            own, legacy, own,
            own.copy(id = "early", timestamp = start - 1), own.copy(id = "late", timestamp = end),
            own.copy(id = "other-day", drawDay = day - 1), own.copy(id = "other-draw", drawIds = listOf("other")),
            own.copy(id = "another-user", userId = "bob"), own.copy(id = "unowned", userId = null),
        )
        for (requested in listOf("all", "bob")) {
            val scope = ArchiveScope(seller, requested)
            assertEquals(seller.id, scope.owner)
            val sales = scheduledArchiveSales(period, scope, tickets)
            val entry = sales.entries.single()
            assertEquals(ArchiveDayTotals(20.0, 2.5, 25.0, -7.5, 2.0), entry.totals)
            assertEquals(results, entry.draws.single().results)
            val records = sales.recordsByOwner!!.getValue(seller.id)
            assertEquals(listOf("legacy", "own"), records.map { it.ticketId })
            assertEquals(day, archiveCreateTicket(records.first()).drawDay)
            val receipt = archiveCreateTicket(records.last())
            assertEquals(own.timestamp, receipt.timestamp)
            assertEquals(true, receipt.isPaid)
            assertEquals(25.0, receipt.totalPrize!!, 0.0)
            assertEquals(1.25, receipt.commission, 0.0)
        }
    }

    @Test
    fun adminSelectsAllOrOneOwnerAndLegacyMultidrawIsSlicedToTheArchivedDraw() {
        val first = Entry("12", 2.0, 2.0, GameType.CHANCE, prize = 4.0)
        val other = Entry("34", 8.0, 8.0, GameType.CHANCE, prize = 21.0)
        val multi = ticket("multi").copy(
            drawDay = null, drawIds = listOf("other", "d"),
            drawEntries = listOf(DrawEntryGroup("other", "Otro", listOf(other), 8.0), DrawEntryGroup("d", "Viejo", listOf(first), 2.0)),
            entries = listOf(first, other),
        )
        val bob = ticket("bob-sale").copy(userId = "bob")
        val tickets = listOf(multi, bob)
        val all = scheduledArchiveSales(period, ArchiveScope(admin, "all"), tickets)
        assertEquals(setOf("ana", "bob"), all.entries.map { it.userId }.toSet())
        val mine = all.entries.single { it.userId == "ana" }
        assertEquals(ArchiveDayTotals(2.0, 0.25, 4.0, -2.25, 1.0), mine.totals)
        val receipt = archiveCreateTicket(all.recordsByOwner!!.getValue("ana").single())
        assertEquals(listOf("d"), receipt.drawIds)
        assertEquals(listOf("Viernes"), receipt.drawNames)
        assertEquals(listOf(first), receipt.entries)
        assertEquals(2.0, receipt.total, 0.0)
        assertEquals(4.0, receipt.totalPrize!!, 0.0)
        val one = scheduledArchiveSales(period, ArchiveScope(admin, "bob"), tickets)
        assertEquals("bob", one.entries.single().userId)
        assertEquals(listOf("bob-sale"), one.recordsByOwner!!.values.single().map { it.ticketId })
    }

    @Test
    fun missingResultsDoNotResurrectAnOldSnapshotAndMisdatedPeriodsFail() {
        val snapshot = mapOf("digitsMode" to 4L, "closeTime" to "13:45", "results" to listOf("9999", "1111", "2222"))
        val cleared = archivePeriodFromMap(date, (metadata - "results") + ("drawSnapshot" to snapshot))
        assertEquals(4, cleared.draw.digitsMode)
        assertEquals("13:45", cleared.draw.closeTime)
        assertEquals(emptyList<String>(), cleared.draw.results)
        assertEquals(emptyList<Any>(), cleared.archivedResults())
        assertEquals(results, period.archivedResults().single().results)
        assertThrows(IllegalArgumentException::class.java) { archivePeriodFromMap(date, metadata + ("drawDay" to day + 1)) }
        assertThrows(IllegalArgumentException::class.java) { archivePeriodFromMap(date, metadata + ("endAt" to end + 1)) }
    }

    @Test
    fun snapshotPairSettlesUnupdatedTicketsButIncompletePairsKeepPersistedPrizes() {
        val snapshot = mapOf("digitsMode" to 2L, "resultDay" to day)
        val prices = mapOf(
            "pricePerTime" to 1L, "commissionRate" to 0.99,
            "chancePrices" to listOf(mapOf("id" to "hist", "name" to "Histórico", "isDefault" to true,
                "value" to 1L, "payouts" to mapOf("first" to 7L))),
        )
        val legacy = ticket("early").copy(drawDay = null)
        fun sales(fields: Map<String, Any?>) = scheduledArchiveSales(
            archivePeriodFromMap(date, fields), ArchiveScope(seller, "all"), listOf(legacy),
        )
        val both = metadata + mapOf("drawSnapshot" to snapshot, "prizeSettings" to prices)
        val archive = sales(both)
        val shared = archiveCreateTicket(archive.recordsByOwner!!.getValue("ana").single())
        assertEquals(70.0, shared.entries.single().prize!!, 0.0)
        assertEquals("1er", shared.entries.single().winningPosition)
        assertEquals(true, shared.isPaid)
        assertEquals(ArchiveDayTotals(10.0, 1.25, 70.0, -61.25, 1.0), archive.entries.single().totals)
        assertEquals(25.0, sales(both - "prizeSettings").entries.single().totals.totalPrizes, 0.0)
        assertEquals(25.0, sales(both - "drawSnapshot").entries.single().totals.totalPrizes, 0.0)
        assertEquals(0.0, sales(both - "results").entries.single().totals.totalPrizes, 0.0)
    }

    @Test
    fun legacyRecordUsesArchiveDateForReceiptWithoutOverwritingExplicitDay() {
        val source = scheduledArchiveSales(period, ArchiveScope(seller, "all"), listOf(ticket("id")))
            .recordsByOwner!!.getValue("ana").single()
        val earlier = date.minusDays(1)
        val legacy = source.copy(businessDate = earlier.toString(), ticketSnapshot = source.ticketSnapshot.copy(drawDay = null))
        assertEquals(earlier.toEpochDay(), archiveCreateTicket(legacy).drawDay)
        assertEquals(day, archiveCreateTicket(source.copy(businessDate = earlier.toString())).drawDay)
        assertNull(archiveCreateTicket(legacy.copy(businessDate = "")).drawDay)
    }
}
