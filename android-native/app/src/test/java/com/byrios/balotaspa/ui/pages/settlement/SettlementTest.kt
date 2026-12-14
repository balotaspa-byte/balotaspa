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
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.ui.pages.stats.STATS_SCOPE_GLOBAL
import com.byrios.balotaspa.ui.pages.stats.resolveStatsScope
import com.byrios.balotaspa.ui.pages.stats.statsComputeReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettlementTest {
    private val admin = AppUser("admin", "Admin", "admin", role = UserRole.CEO)
    private val ana = AppUser("a", "Ana", "ana", role = UserRole.VENDEDOR, commission = 0.1, excessThreshold = 100.0)
    private val luis = ana.copy(id = "b", excessThreshold = null)
    private val draw = Draw("d", results = listOf("34", "25", "56"), excessThreshold = 200.0)
    private val settings = AppSettings()

    private fun sale(id: String, user: AppUser, pieces: Double, amount: Double = pieces) =
        Ticket(id, userId = user.id, drawIds = listOf(draw.id), total = amount,
            entries = listOf(Entry("25", amount, pieces, GameType.CHANCE)))

    @Test
    fun individualAndGlobalExcludeExcessFromSalesPrizesAndCommissionButNotTheCustomerTicket() {
        val ticket = sale("1", ana, 105.0)
        val tickets = listOf(ticket, sale("2", luis, 190.0), sale("3", admin, 3.0))
        val cut = draw.copy(excessBaseline = mapOf("globalExcess" to mapOf("25" to 5.0)))
        fun settle(scope: String, user: AppUser, users: List<AppUser>) =
            settlementComputeStats(tickets, users, listOf(cut), settings, scope, user)
        val users = listOf(ana, luis)
        val own = settle("local", ana, emptyList())
        assertEquals(100.0, own.sales, 0.0)
        assertEquals(800.0, own.prizes, 0.0)
        assertEquals(10.0, own.commission, 0.0)
        assertEquals(-710.0, own.netProfit, 0.0)
        assertEquals(own, settle(ana.id, admin, users))
        assertEquals(own, settle("global", ana, emptyList()))
        assertEquals(own, settle(luis.id, ana, emptyList()))
        assertEquals(840.0, calculateTicketPayoutForDraw(ticket, cut, settings), 0.0)
        assertEquals(105.0, ticket.total, 0.0)

        val global = settle("global", admin, users)
        assertEquals(293.0, global.sales, 0.0)
        assertEquals(2344.0, global.prizes, 0.0)
        assertEquals(29.6, global.commission, 0.0)
        assertEquals(-2080.6, global.netProfit, 0.0)
        val report = statsComputeReport(cut, tickets, settings, resolveStatsScope(STATS_SCOPE_GLOBAL, admin, users))
        assertEquals(global.sales, report.net.totalSoldMoney, 0.0)
        assertEquals(global.prizes, report.net.totalPrizes, 0.0)
        assertEquals(mapOf("25" to 5.0), report.excess)
    }

    @Test
    fun mixedPricesAndRatesAreAppliedPerTicketAndOnlyToItsCoveredNumbers() {
        val a = sale("1", ana, 60.0).copy(commissionRateApplied = 0.1)
        val b = sale("2", ana, 60.0, 120.0).let { ticket ->
            ticket.copy(entries = listOf(ticket.entries.single().copy(priceId = "doble"),
                Entry("99", 30.0, 30.0, GameType.CHANCE)), total = 150.0, commissionRateApplied = 0.2)
        }
        val prices = settings.copy(chancePrices = settings.chancePrices +
            ChancePrice("doble", "Doble", 2.0, payouts = ChancePayouts(second = 16.0)))
        val result = settlementComputeStats(listOf(b, a), emptyList(), listOf(draw), prices, "local", ana)
        // 50/60 piezas cubiertas en ambos tickets del 25. Del 99 se cubren las 30 completas.
        assertEquals(180.0, result.sales, 0.0)
        assertEquals(1200.0, result.prizes, 0.0)
        assertEquals(31.0, result.commission, 0.0)
        assertEquals(-1051.0, result.netProfit, 0.0)
    }

    @Test
    fun zeroAndMissingThresholdsStayDistinctAndCoverageIsSeparateForEachDraw() {
        val d1 = draw.copy(excessThreshold = 0.0)
        val d2 = Draw("next", excessThreshold = null)
        val ticket = sale("1", luis, 8.0).copy(drawIds = listOf(d1.id, d2.id))
        val global = settlementComputeStats(listOf(ticket), listOf(luis), listOf(d1, d2), settings, "global", admin)
        val row = global.draws.single()
        assertEquals(d2.id, row.drawId)
        assertEquals(8.0, row.sales, 0.0)
        assertEquals(0.0, row.prizes, 0.0)
        assertEquals(0.8, row.commission, 0.0)
        assertTrue(settlementComputeStats(listOf(ticket), emptyList(), listOf(d1), settings, "local", luis).draws.isEmpty())
    }

    @Test
    fun totalsAddTheCentsLiquidatedToEachSeller() {
        val users = listOf(ana, luis).map { it.copy(excessThreshold = 1.0) }
        val tickets = users.map { sale(it.id, it, 3.0, 1.0) }
        val global = settlementComputeStats(tickets, users, listOf(draw), settings, "global", admin)
        assertEquals(0.66, global.sales, 0.0)
        assertEquals(0.06, global.commission, 0.0)
        assertEquals(16.0, global.prizes, 0.0)
        val report = statsComputeReport(draw, tickets, settings, resolveStatsScope(STATS_SCOPE_GLOBAL, admin, users))
        assertEquals(global.sales, report.net.totalSoldMoney, 0.0)
    }
}
