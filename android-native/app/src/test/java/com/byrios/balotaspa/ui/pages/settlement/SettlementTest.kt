package com.byrios.balotaspa.ui.pages.settlement

import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.ChancePayouts
import com.byrios.balotaspa.core.ChancePrice
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.allocateBacking
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.core.SalesWindow
import com.byrios.balotaspa.core.getBusinessDayStart
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.ui.pages.archives.ArchiveRecord
import com.byrios.balotaspa.ui.pages.archives.ArchiveScope
import com.byrios.balotaspa.ui.pages.settlementOwner
import com.byrios.balotaspa.ui.pages.dashboard.dashboardComputeData
import com.byrios.balotaspa.ui.pages.stats.StatsFilter
import com.byrios.balotaspa.ui.pages.stats.statsReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class SettlementTest {
    private val admin = AppUser("admin", "Admin", "admin", role = UserRole.CEO)
    private val ana = AppUser("a", "Ana", "ana", role = UserRole.VENDEDOR, commission = 0.1, excessThreshold = 100.0)
    private val luis = ana.copy(id = "b", excessThreshold = null)
    private val draw = Draw("d", results = listOf("34", "25", "56"), excessThreshold = 200.0)
    private val settings = AppSettings()

    private fun sale(id: String, user: AppUser, pieces: Double, amount: Double = pieces) =
        Ticket(id, userId = user.id, drawIds = listOf(draw.id), total = amount,
            entries = listOf(Entry("25", amount, pieces, GameType.CHANCE)))

    private fun settle(tickets: List<Ticket>, users: List<AppUser>, draws: List<Draw>, settings: AppSettings,
                       scope: String, user: AppUser): SettlementStats {
        val owner = settlementOwner(user, scope)
        val backing = allocateBacking(tickets, draws, users + user, settings)
        return settlementComputeStats(backing.filter { owner == null || it.ticket.userId == owner })
    }

    @Test
    fun individualAndGlobalExcludeExcessFromSalesPrizesAndCommissionButNotTheCustomerTicket() {
        val ticket = sale("1", ana, 105.0)
        val tickets = listOf(ticket, sale("2", luis, 190.0), sale("3", admin, 3.0))
        val cut = draw.copy(excessBaseline = mapOf("globalExcess" to mapOf("25" to 5.0)))
        fun forScope(scope: String, user: AppUser, users: List<AppUser>) =
            settle(tickets, users, listOf(cut), settings, scope, user)
        val users = listOf(ana, luis)
        val own = forScope("local", ana, emptyList())
        assertEquals(100.0, own.sales, 0.0)
        assertEquals(800.0, own.prizes, 0.0)
        assertEquals(10.0, own.commission, 0.0)
        assertEquals(-710.0, own.netProfit, 0.0)
        assertEquals(own, forScope(ana.id, admin, users))
        assertEquals(own, forScope("global", ana, emptyList()))
        assertEquals(own, forScope(luis.id, ana, emptyList()))
        assertEquals(840.0, calculateTicketPayoutForDraw(ticket, cut, settings), 0.0)
        assertEquals(105.0, ticket.total, 0.0)

        val global = forScope("global", admin, users)
        assertEquals(293.0, global.sales, 0.0)
        assertEquals(2344.0, global.prizes, 0.0)
        assertEquals(29.6, global.commission, 0.0)
        assertEquals(-2080.6, global.netProfit, 0.0)
        val rows = allocateBacking(tickets, listOf(cut), users + admin, settings)
        val report = statsReport(rows, StatsFilter.PRINCIPAL)
        assertEquals(global.sales, report.money, 0.0)
        assertEquals(global.prizes, report.prizes, 0.0)
        val dashboard = dashboardComputeData(rows, users, null)
        assertEquals(global.netProfit, dashboard.utility, 0.0)
        assertEquals(own.netProfit, dashboard.sellers.single { it.id == ana.id }.utility, 0.0)
    }

    @Test
    fun mixedPricesAndRatesAreAppliedPerTicketAndOnlyToItsCoveredNumbers() {
        val a = sale("1", ana, 60.0).copy(timestamp = 10L, commissionRateApplied = 0.1)
        val b = sale("2", ana, 60.0, 120.0).let { ticket ->
            ticket.copy(entries = listOf(ticket.entries.single().copy(priceId = "doble"),
                Entry("99", 30.0, 30.0, GameType.CHANCE)), total = 150.0, timestamp = 20L, commissionRateApplied = 0.2)
        }
        val prices = settings.copy(chancePrices = settings.chancePrices +
            ChancePrice("doble", "Doble", 2.0, payouts = ChancePayouts(second = 16.0)))
        val rows = allocateBacking(listOf(b, a), listOf(draw), listOf(ana), prices)
        val result = settlementComputeStats(rows)
        assertEquals(listOf(60.0, 40.0), rows.map { it.plays.first().pieces })
        assertEquals(960.0, rows.last().customerPrize, 0.0)
        assertEquals(640.0, rows.last().prize, 0.0)
        assertEquals(320.0, rows.last().excessPrize, 0.0)
        assertEquals(calculateTicketPayoutForDraw(b, draw, prices), rows.last().customerPrize, 0.0)
        assertEquals(170.0, result.sales, 0.0)
        assertEquals(1120.0, result.prizes, 0.0)
        assertEquals(28.0, result.commission, 0.0)
        assertEquals(-978.0, result.netProfit, 0.0)
    }

    @Test
    fun zeroAndMissingThresholdsStayDistinctAndCoverageIsSeparateForEachDraw() {
        val d1 = draw.copy(excessThreshold = 0.0)
        val d2 = Draw("next", excessThreshold = null)
        val ticket = sale("1", luis, 8.0).copy(drawIds = listOf(d1.id, d2.id))
        val global = settle(listOf(ticket), listOf(luis), listOf(d1, d2), settings, "global", admin)
        val row = global.draws.single()
        assertEquals(d2.id, row.drawId)
        assertEquals(8.0, row.sales, 0.0)
        assertEquals(0.0, row.prizes, 0.0)
        assertEquals(0.8, row.commission, 0.0)
        assertTrue(settle(listOf(ticket), emptyList(), listOf(d1), settings, "local", luis).draws.isEmpty())
    }

    @Test
    fun totalsAddTheCentsLiquidatedToEachSeller() {
        val users = listOf(ana, luis).map { it.copy(excessThreshold = 1.0) }
        val tickets = users.map { sale(it.id, it, 3.0, 1.0) }
        val rows = allocateBacking(tickets, listOf(draw), users + admin, settings)
        val global = settlementComputeStats(rows)
        assertEquals(0.66, global.sales, 0.0)
        assertEquals(0.06, global.commission, 0.0)
        assertEquals(16.0, global.prizes, 0.0)
        assertEquals(global.sales, statsReport(rows, StatsFilter.PRINCIPAL).money, 0.0)
    }

    @Test
    fun fractionalWinningPlaysCannotChargeTheHouseMoreThanTheCustomerReceives() {
        val seller = ana.copy(excessThreshold = 0.9)
        val plays = listOf("10", "20").map { Entry(it, 1.0, 1.0, GameType.CHANCE, prize = 0.006) }
        val ticket = sale("tiny", seller, 2.0).copy(entries = plays, totalPrize = 0.012)
        val row = allocateBacking(listOf(ticket), listOf(draw), listOf(seller), settings, useStoredPrizes = true).single()
        assertEquals(0.01, row.customerPrize, 0.0)
        assertEquals(0.01, row.prize, 0.0)
        assertEquals(0.0, row.excessPrize, 0.0)
        assertEquals(row.prize, statsReport(listOf(row), StatsFilter.PRINCIPAL).prizes, 0.0)
    }

    @Test
    fun pastDateUsesItsOwnWinningPlaysAndAppliesCoverageToAdvanceSales() {
        val date = LocalDate.of(2026, 12, 4)
        val day = date.toEpochDay()
        val first = sale("1", luis, 105.0)
        val ticket = first.copy(drawDay = day, timestamp = getBusinessDayStart(date.minusDays(2)),
            entries = first.entries.map { it.copy(prize = 420.0) }, totalPrize = 420.0, commissionRateApplied = 0.1)
        val pastDraw = draw.copy(name = "Viernes", excessThreshold = null)
        val record = ArchiveRecord("r", date.toString(), luis.id, "Luis", ticket.id, null, ticket.timestamp,
            ticket, normalizeTicketDrawEntries(ticket), listOf(pastDraw))
        val history = settlementHistory(date, ArchiveScope(luis, "all"), listOf(record,
            record.copy(businessDate = date.minusDays(1).toString(), ticketId = "other-day"),
            record.copy(userId = ana.id, ticketId = "another-seller")), emptyList())
        val currentDraw = draw.copy(name = "Lunes", results = listOf("55", "99", "21"), excessThreshold = 100.0)
        val stats = settlementComputeStats(allocateBacking(history.tickets, history.drawsForCoverage(listOf(currentDraw)),
            listOf(luis), settings, day, useStoredPrizes = true))
        assertEquals("Viernes", stats.draws.single().drawName)
        assertEquals(100.0, stats.sales, 0.0)
        assertEquals(400.0, stats.prizes, 0.0)
        assertEquals(10.0, stats.commission, 0.0)
        assertEquals(-310.0, stats.netProfit, 0.0)
    }

    @Test
    fun legacyDayStopsAtTwoInPanamaAndDoesNotCountArchivedCopiesOrAdoptedPresalesTwice() {
        val date = LocalDate.of(2026, 12, 4)
        val start = getBusinessDayStart(date)
        val end = getBusinessDayStart(date.plusDays(1))
        val first = sale("1", luis, 10.0).copy(timestamp = start)
        val last = first.copy(id = "2", timestamp = end - 1, drawIds = listOf("other"))
        val archived = ArchiveRecord("r", date.toString(), luis.id, "Luis", first.id, null, start,
            first.copy(userId = null), normalizeTicketDrawEntries(first), listOf(draw))
        val candidates = listOf(first, last, first.copy(id = "early", timestamp = start - 1), last.copy(id = "late", timestamp = end),
            first.copy(id = "moved", drawDay = date.toEpochDay() + 1), first.copy(id = "presale", timestamp = start + 1))
        val next = SalesWindow(start + 1, end + 86_400_000, draw.id, date.toEpochDay() + 1)
        val own = settlementHistory(date, ArchiveScope(luis, "all"), listOf(archived), candidates, next)
        assertEquals(listOf("1", "2"), own.tickets.map { it.id })
        assertTrue(own.tickets.all { it.userId == luis.id })
        val winner = first.copy(totalPrize = 20.0)
        val recovered = settlementHistory(date, ArchiveScope(luis, "all"), emptyList(), listOf(winner)).tickets.single()
        assertEquals(20.0, recovered.entries.single().prize!!, 0.0)
        assertEquals(null, winner.entries.single().prize)
        assertThrows(IllegalArgumentException::class.java) {
            settlementHistory(date, ArchiveScope(luis, "all"), emptyList(), listOf(winner.copy(
                entries = winner.entries + Entry("26", 1.0, 1.0, GameType.CHANCE))))
        }
    }
}
