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

    private fun seller(id: String, threshold: Double?) =
        AppUser(id = id, name = id, username = id, role = UserRole.VENDEDOR, excessThreshold = threshold)

    private fun sale(userId: String?, vararg entries: Entry) = ticket("t-$userId", *entries).copy(userId = userId)

    private val admin = AppUser(id = "admin", name = "Admin", username = "admin", role = UserRole.CEO)

    private fun globalScope(vararg sellers: AppUser) = resolveStatsScope(STATS_SCOPE_GLOBAL, admin, sellers.toList())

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
        fun excess(user: AppUser, requestedScope: String): Map<String, Double> {
            val scope = resolveStatsScope(requestedScope, user, listOf(ana, luis))
            val report = statsComputeReport(sharedDraw, tickets.filter(scope::includes), settings, scope)
            return scope.reportedExcess(sharedDraw, report)
        }
        assertEquals(mapOf("07" to 3.0), excess(ana, STATS_SCOPE_GLOBAL))
        assertEquals(mapOf("07" to 5.0), excess(luis, "user:a"))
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
    fun palesAreIgnoredAndNoThresholdChangesNothing() {
        val pale = Entry("3412", 2.0, 1.0, GameType.PALE)
        val gross = statsComputeDrawData(draw, listOf(ticket("t1", chance("70", 30.0), pale)), settings)
        assertEquals(mapOf("70" to 30.0), gross.salesByNumber)
        assertEquals(30.0, gross.totalSoldMoney, 1e-9)
        assertSame(gross, statsWithoutExcess(gross, null, hasResults = true))
        assertEquals(10.0, statsWithoutExcess(gross, 10.0, hasResults = true).totalSoldMoney, 1e-9)

        val closed = Draw(id = "d1", isActive = false)
        assertTrue(statsDrawsForReport(listOf(closed), listOf(ticket("t2", pale)), 600, isGlobal = true).isEmpty())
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

    @Test
    fun globalReportCountsEachSellerOnlyUpToTheirOwnThreshold() {
        val sharedDraw = Draw(id = "d1", excessThreshold = 120.0)
        val ana = seller("ana", 100.0)
        val luis = seller("luis", 200.0)
        val eva = seller("eva", null)
        val tickets = listOf(
            sale(ana.id, chance("25", 105.0), chance("40", 30.0)),
            sale(luis.id, chance("25", 150.0)),
            sale(eva.id, chance("25", 130.0)),
        )
        val report = statsComputeReport(sharedDraw, tickets, settings, globalScope(ana, luis, eva))

        assertEquals(mapOf("25" to 385.0, "40" to 30.0), report.total.salesByNumber)
        assertEquals(mapOf("25" to 370.0, "40" to 30.0), report.net.salesByNumber)
        assertEquals(mapOf("25" to 15.0), report.excess)
        assertEquals(415.0, report.total.totalSoldMoney, 1e-9)
        assertEquals(400.0, report.net.totalSoldMoney, 1e-9)
        assertEquals(400.0, report.net.totalFractions, 1e-9)
        report.total.salesByNumber.forEach { (number, pieces) ->
            assertEquals(pieces, (report.net.salesByNumber[number] ?: 0.0) + (report.excess[number] ?: 0.0), 1e-9)
        }
    }

    @Test
    fun usersWithoutAnyThresholdAreNotCapped() {
        val ana = seller("ana", 100.0)
        val luis = seller("luis", null)
        val tickets = listOf(sale(ana.id, chance("25", 105.0)), sale(luis.id, chance("25", 300.0)))
        val noDrawThreshold = Draw(id = "d1")

        val mixed = globalScope(ana, luis)
        val report = statsComputeReport(noDrawThreshold, tickets, settings, mixed)
        assertTrue(mixed.hasThreshold(noDrawThreshold))
        assertEquals(mapOf("25" to 400.0), report.net.salesByNumber)
        assertEquals(mapOf("25" to 5.0), report.excess)

        val nobody = globalScope(seller("ana", null), seller("luis", null))
        val untouched = statsComputeReport(noDrawThreshold, tickets, settings, nobody)
        assertFalse(nobody.hasThreshold(noDrawThreshold))
        assertEquals(untouched.total, untouched.net)
        assertTrue(untouched.excess.isEmpty())
    }

    @Test
    fun salesFromUnknownSellersUseTheDrawThreshold() {
        val sharedDraw = Draw(id = "d1", excessThreshold = 50.0)
        val tickets = listOf(sale("ghost", chance("25", 70.0)), sale(null, chance("25", 60.0)))
        val report = statsComputeReport(sharedDraw, tickets, settings, globalScope(seller("ana", 10.0)))

        assertEquals(mapOf("25" to 100.0), report.net.salesByNumber)
        assertEquals(mapOf("25" to 30.0), report.excess)
    }

    @Test
    fun globalMoneyAndPrizesAreScaledSellerBySeller() {
        val ana = seller("ana", 10.0)
        val luis = seller("luis", 30.0)
        val tickets = listOf(sale(ana.id, chance("34", 20.0)), sale(luis.id, chance("34", 20.0)))
        val report = statsComputeReport(draw, tickets, settings, globalScope(ana, luis))

        assertEquals(40.0, report.total.totalSoldMoney, 1e-9)
        assertEquals(320.0, report.total.totalPrizes, 1e-9)
        assertEquals(30.0, report.net.totalSoldMoney, 1e-9)
        assertEquals(240.0, report.net.totalPrizes, 1e-9)
    }

    @Test
    fun globalCutDiscountsTheExcessAlreadyReported() {
        val ana = seller("ana", null)
        val scope = globalScope(ana)
        val tickets = listOf(sale(ana.id, chance("25", 115.0)))
        val cutDraw = Draw(
            id = "d1",
            excessThreshold = 100.0,
            excessBaseline = mapOf(STATS_GLOBAL_BASELINE_KEY to mapOf("25" to 10.0)),
        )
        val report = statsComputeReport(cutDraw, tickets, settings, scope)

        assertEquals(mapOf("25" to 15.0), report.excess)
        assertEquals(mapOf("25" to 5.0), scope.reportedExcess(cutDraw, report))
        assertEquals(report.excess, scope.baselineCounts(report))

        // El corte global anterior guardaba ventas, no excedente: ya no se usa.
        val legacyCut = cutDraw.copy(excessBaseline = mapOf("global" to mapOf("25" to 110.0)))
        assertEquals(report.excess, scope.reportedExcess(legacyCut, report))
    }

    @Test
    fun adminOwnSalesCutStillCountsPieces() {
        val scope = resolveStatsScope(STATS_SCOPE_MINE, admin, emptyList())
        val cutDraw = Draw(
            id = "d1",
            excessThreshold = 100.0,
            excessBaseline = mapOf("local" to mapOf("25" to 110.0)),
        )
        val report = statsComputeReport(cutDraw, listOf(sale(admin.id, chance("25", 115.0))), settings, scope)

        assertEquals(mapOf("25" to 15.0), report.excess)
        assertEquals(mapOf("25" to 5.0), scope.reportedExcess(cutDraw, report))
        assertEquals(mapOf("25" to 115.0), scope.baselineCounts(report))
    }
}
