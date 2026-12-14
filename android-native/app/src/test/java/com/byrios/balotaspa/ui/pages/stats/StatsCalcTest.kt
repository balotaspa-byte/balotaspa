package com.byrios.balotaspa.ui.pages.stats

import com.byrios.balotaspa.core.AppSettings
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.allocateBacking
import com.byrios.balotaspa.core.formatExcessText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsCalcTest {
    private val admin = AppUser("admin", "Admin", "admin", role = UserRole.CEO)
    private val ana = AppUser("ana", "Ana", "ana", role = UserRole.VENDEDOR, excessThreshold = 100.0)
    private val luis = ana.copy(id = "luis", excessThreshold = 200.0)
    private val users = listOf(ana, luis, admin)
    private val draw = Draw("d", results = listOf("34", "25", "56"),
        excessBaseline = mapOf("globalExcess" to mapOf("25" to 10.0)))
    private fun chance(pieces: Double, number: String = "25") = Entry(number, pieces, pieces, GameType.CHANCE)
    private fun ticket(id: String, user: AppUser, vararg entries: Entry) =
        Ticket(id, userId = user.id, drawIds = listOf(draw.id), drawDay = 20_000, entries = entries.toList(),
            total = entries.sumOf { it.amount })

    @Test
    fun globalAddsBackedPiecesPerUserAndAnIndividualGridOpensOnlyItsShareOfTheOriginalTicket() {
        val first = ticket("z", ana, chance(80.0)).copy(timestamp = 10)
        val crossing = ticket("a", ana, chance(15.0), chance(10.0, "0025"), chance(4.0, "00")).copy(timestamp = 11)
        val other = ticket("b", luis, chance(150.0))
        val rows = allocateBacking(listOf(crossing, other, first), listOf(draw), users, AppSettings())
        val global = statsReport(rows, StatsFilter.PRINCIPAL)
        assertEquals(mapOf("25" to 250.0, "00" to 4.0), global.grid)
        assertEquals(254.0, global.money, 0.0)
        assertEquals(2000.0, global.prizes, 0.0)
        assertEquals(listOf(StatsFilter.PRINCIPAL), reportFilters(admin.role))
        assertEquals(listOf(StatsFilter.PRINCIPAL, StatsFilter.EXCESS), reportFilters(ana.role))

        fun report(user: AppUser, requested: String, filter: StatsFilter): StatsReport {
            val scope = resolveStatsScope(requested, user, users)
            return statsReport(statsDrawsForReport(listOf(draw), rows, 600, scope, user.role).single().tickets, filter)
        }
        val adminIndividual = report(admin, "user:ana", StatsFilter.PRINCIPAL)
        val mine = report(ana, STATS_SCOPE_GLOBAL, StatsFilter.PRINCIPAL)
        assertEquals(adminIndividual, mine)
        assertEquals(listOf(80.0, 20.0), mine.details.getValue("25").map { it.totalPieces })
        val excess = report(ana, "user:luis", StatsFilter.EXCESS)
        assertEquals("Sorteo\n25-5", formatExcessText("Sorteo", "", excess.rows))
        val detail = excess.details.getValue("25").single()
        assertEquals(5.0, detail.totalAmount, 0.0)
        assertSame(crossing, detail.ticket)
        assertEquals(29.0, detail.ticket.total, 0.0)
        assertTrue(report(luis, STATS_SCOPE_GLOBAL, StatsFilter.EXCESS).grid.isEmpty())
    }

    @Test
    fun tiesUseSequenceThenIdAndKeepEntryOrderWithAnIndependentBalanceForTheNextOccurrence() {
        val seller = ana.copy(excessThreshold = 1.125)
        val a = ticket("a", seller, chance(0.75)).copy(sequenceNumber = 1)
        val b = ticket("b", seller, chance(0.25), chance(0.25)).copy(sequenceNumber = 1)
        val earlierId = ticket("0", seller, chance(0.5)).copy(sequenceNumber = 2)
        val next = earlierId.copy(id = "next", drawDay = 20_001)
        val input = listOf(earlierId, next, b, a)
        fun allocate(input: List<Ticket>) = allocateBacking(input, listOf(draw), listOf(seller), AppSettings())
        val rows = allocate(input)
        assertEquals(rows, allocate(input.reversed()))
        assertEquals(listOf(0.25, 0.125), rows.single { it.ticket.id == "b" }.plays.map { it.pieces })
        assertEquals(0.5, rows.single { it.ticket.id == "0" }.plays.single().excessPieces, 0.0)
        assertEquals(0.5, rows.single { it.ticket.id == "next" }.plays.single().pieces, 0.0)
        val firstDay = rows.filter { it.day == 20_000L }
        assertEquals(mapOf("25" to 1.125), statsReport(firstDay, StatsFilter.PRINCIPAL).grid)
        assertEquals(mapOf("25" to 0.625), statsReport(firstDay, StatsFilter.EXCESS).grid)
    }

    @Test
    fun reportsIgnoreLegacyGamesAndKeepAnActiveIndividualDrawEvenWithoutSales() {
        val open = Draw("d", isActive = true)
        val pale = Entry("3412", 2.0, 1.0, GameType.PALE)
        val bills = Entry("0034", 3.0, 1.0, GameType.BILLETE)
        val rows = allocateBacking(listOf(ticket("old", luis, pale, bills)), listOf(open), users, AppSettings())
        assertTrue(statsReport(rows, StatsFilter.PRINCIPAL).details.isEmpty())
        val mine = resolveStatsScope(STATS_SCOPE_MINE, ana, users)
        assertEquals(listOf(StatsActiveDraw(open, emptyList())), statsDrawsForReport(listOf(open), rows, 600, mine, ana.role))
        val all = resolveStatsScope(STATS_SCOPE_GLOBAL, admin, users)
        assertTrue(statsDrawsForReport(listOf(open), rows, 600, all, admin.role).isEmpty())
    }

    @Test
    fun fullyExcessDrawRemainsAvailableOnlyInTheSellersReport() {
        val closed = draw.copy(isActive = false, excessThreshold = 0.0)
        val seller = ana.copy(excessThreshold = null)
        val rows = allocateBacking(listOf(ticket("old", seller, chance(5.0))), listOf(closed), listOf(seller), AppSettings())
        val global = resolveStatsScope(STATS_SCOPE_GLOBAL, admin, listOf(seller))
        val local = resolveStatsScope(STATS_SCOPE_MINE, seller, emptyList())
        assertTrue(statsDrawsForReport(listOf(closed), rows, 600, global, admin.role).isEmpty())
        val mine = statsDrawsForReport(listOf(closed), rows, 600, local, seller.role).single()
        assertTrue(statsReport(mine.tickets, StatsFilter.PRINCIPAL).rows.isEmpty())
        assertEquals(mapOf("25" to 5.0), statsReport(mine.tickets, StatsFilter.EXCESS).grid)
    }
}
