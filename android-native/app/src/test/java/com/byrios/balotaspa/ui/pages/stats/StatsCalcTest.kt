package com.byrios.balotaspa.ui.pages.stats

import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.DrawEntryGroup
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.drawFromMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsCalcTest {
    private val settings = AppSettings()
    private val draw = Draw(id = "d1", results = listOf("12", "34", "56"))

    private fun chance(number: String, pieces: Double) = Entry(number, pieces, pieces, GameType.CHANCE)

    private fun ticket(id: String, vararg entries: Entry) = Ticket(
        id = id,
        drawIds = listOf("d1"),
        drawEntries = listOf(DrawEntryGroup("d1", "D1", entries.toList(), entries.sumOf { it.amount })),
        total = entries.sumOf { it.amount },
    )

    @Test
    fun activeDrawWithNoSalesInTheSelectedScopeCanBeDisplayed() {
        val openDraw = Draw(id = "d1", isActive = true)
        val seller = AppUser(id = "ana", name = "Ana", username = "ana", role = UserRole.VENDEDOR)
        val mine = resolveStatsScope(STATS_SCOPE_MINE, seller, emptyList())
        val otherSale = ticket("other-sale", chance("07", 3.0)).copy(userId = "luis")
        val mineOnly = listOf(otherSale).filter(mine::includes)
        val report = statsDrawsForReport(listOf(openDraw), mineOnly, 600, mine.isGlobal)
        assertEquals(listOf(StatsActiveDraw(openDraw, emptyList())), report)
        assertEquals(0.0, statsComputeDrawData(openDraw, report.single().tickets, settings).totalSoldMoney, 0.0)
        assertTrue(statsDrawsForReport(listOf(openDraw), emptyList(), 600, isGlobal = true).isEmpty())

        val ownSale = ticket("own-sale", chance("08", 2.0)).copy(userId = seller.id)
        val withSales = listOf(otherSale, ownSale).filter(mine::includes)
        assertEquals(listOf(ownSale), statsDrawsForReport(listOf(openDraw), withSales, 600, mine.isGlobal).single().tickets)
    }

    @Test
    fun sellersGetOnlyTheirOwnExcessEvenWithoutAPersonalThreshold() {
        val sharedDraw = drawFromMap("d1", mapOf("reportExcessThreshold" to 10L))!!
        val ana = AppUser(id = "a", name = "Ana", username = "ana", role = UserRole.VENDEDOR)
        val luis = ana.copy(id = "b", name = "Luis", username = "luis", excessThreshold = 4.0)
        val tickets = listOf(
            ticket("one", chance("07", 13.0), chance("15", 10.0)).copy(userId = ana.id),
            ticket("two", chance("07", 9.0), chance("31", 1.0)).copy(userId = luis.id),
        )
        fun report(user: AppUser, requestedScope: String): Map<String, Double> {
            val scope = resolveStatsScope(requestedScope, user, listOf(ana, luis))
            val data = statsComputeDrawData(sharedDraw, tickets.filter(scope::includes), settings)
            return scope.excessByNumber(sharedDraw, data.salesByNumber)
        }
        assertEquals(mapOf("07" to 3.0), report(ana, STATS_SCOPE_GLOBAL))
        assertEquals(mapOf("07" to 5.0), report(luis, "user:a"))
    }

    @Test
    fun withoutExcessSalesAndPrizesDropInProportion() {
        val gross = statsComputeDrawData(draw, listOf(ticket("t1", chance("34", 20.0), chance("70", 30.0))), settings)
        assertEquals(50.0, gross.totalSoldMoney, 1e-9)
        assertEquals(160.0, gross.totalPrizes, 1e-9)

        val net = statsWithoutExcess(gross, 10.0, hasResults = true)
        assertEquals(mapOf("34" to 10.0, "70" to 10.0), net.salesByNumber)
        assertEquals(listOf("34", "70"), net.chanceRows.map { it.number })
        assertEquals(20.0, net.totalFractions, 1e-9)
        assertEquals(20.0, net.salesChance, 1e-9)
        assertEquals(20.0, net.totalSoldMoney, 1e-9)
        assertEquals(80.0, net.totalPrizes, 1e-9)
    }

    @Test
    fun withoutExcessCanTurnAProfitableDrawIntoALoss() {
        val gross = statsComputeDrawData(draw, listOf(ticket("t1", chance("34", 2.0), chance("70", 30.0))), settings)
        assertFalse(gross.isLoss)
        assertTrue(gross.isWinnerDraw)

        val net = statsWithoutExcess(gross, 10.0, hasResults = true)
        assertEquals(12.0, net.totalSoldMoney, 1e-9)
        assertEquals(16.0, net.totalPrizes, 1e-9)
        assertTrue(net.isLoss)
        assertFalse(net.isWinnerDraw)
    }

    @Test
    fun palesStayUntouchedAndNoThresholdChangesNothing() {
        val pale = Entry("3412", 2.0, 1.0, GameType.PALE)
        val gross = statsComputeDrawData(draw, listOf(ticket("t1", chance("70", 30.0), pale)), settings)
        assertSame(gross, statsWithoutExcess(gross, null, hasResults = true))

        val net = statsWithoutExcess(gross, 10.0, hasResults = true)
        assertEquals(2.0, net.salesPale, 1e-9)
        assertEquals(gross.combinations, net.combinations)
        assertEquals(12.0, net.totalSoldMoney, 1e-9)
    }

    @Test
    fun drawsWithoutResultsHaveNoPrizesToScale() {
        val open = Draw(id = "d1")
        val gross = statsComputeDrawData(open, listOf(ticket("t1", chance("70", 30.0))), settings)
        assertTrue(gross.chancePrizeByNumber.isEmpty())

        val net = statsWithoutExcess(gross, 10.0, hasResults = false)
        assertEquals(10.0, net.totalSoldMoney, 1e-9)
        assertEquals(0.0, net.totalPrizes, 1e-9)
        assertFalse(net.isWinnerDraw)
    }
}
