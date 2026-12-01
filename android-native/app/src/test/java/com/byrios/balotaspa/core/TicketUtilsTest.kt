package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TicketUtilsTest {
    private val settings = AppSettings()
    private val drawA = Draw(id = "a", name = "A", digitsMode = 2, results = listOf("12", "34", "56"))
    private val drawB = Draw(id = "b", name = "B", digitsMode = 2)
    private val drawMap = mapOf("a" to drawA, "b" to drawB)
    private val seller = AppUser(id = "u1", name = "Ana", username = "ana", role = UserRole.VENDEDOR, commission = 0.1, sellerId = "SELL01")

    private fun chance(number: String, amount: Double) = Entry(number, amount, amount, GameType.CHANCE)
    private fun pale(number: String, amount: Double) = Entry(number, amount, 1.0, GameType.PALE)

    private fun twoDrawTicket() = Ticket(
        id = "t1",
        drawIds = listOf("a", "b"),
        drawNames = listOf("A", "B"),
        drawEntries = listOf(
            DrawEntryGroup("a", "A", listOf(chance("12", 1.0), pale("3412", 0.5)), 1.5),
            DrawEntryGroup("b", "B", listOf(chance("12", 2.0)), 2.0),
        ),
        sellerName = "Ana",
    )

    @Test
    fun salesAllowOnlyTwoDigitChancesForOneMatchingDraw() {
        val group = DrawEntryGroup("a", "A", listOf(chance("00", 1.0), chance("09", 2.0)), 3.0)
        validateSaleGroups(listOf("a"), listOf(group))
        assertThrows(StoreException::class.java) { validateSaleGroups(emptyList(), emptyList()) }
        assertThrows(StoreException::class.java) { validateSaleGroups(listOf("a"), emptyList()) }
        assertThrows(StoreException::class.java) { validateSaleGroups(listOf("a"), listOf(group, group)) }
        assertThrows(StoreException::class.java) { validateSaleGroups(listOf("a", "b"), listOf(group, group.copy(drawId = "b"))) }
        assertThrows(StoreException::class.java) { validateSaleGroups(listOf("b"), listOf(group)) }
        assertThrows(StoreException::class.java) { validateSaleGroups(listOf("a"), listOf(group.copy(entries = emptyList()))) }
        for (invalid in listOf(
            pale("1234", 1.0),
            chance("ab", 1.0),
            chance("7", 1.0),
            chance("123", 1.0),
            chance("12", 1.0).copy(type = GameType.BILLETE),
            chance("12", 1.0).copy(type = GameType.BILLETE_ESPECIAL),
        )) {
            assertThrows(StoreException::class.java) { validateSaleGroups(listOf("a"), listOf(group.copy(entries = group.entries + invalid))) }
        }
    }

    @Test
    fun salesOnlyWriteToActiveRegularOpenDraws() {
        val open = Draw(id = "open", name = "Abierto", digitsMode = 2, closeTimeSort = 20 * 60)
        val draws = listOf(
            open,
            open.copy(id = "results", results = listOf("12", "34", "56")),
            open.copy(id = "inactive", isActive = false),
            open.copy(id = "special", drawType = "special"),
        )
        requireOpenSaleDraws(listOf("open"), draws, nowMinutes = 19 * 60 + 59)
        for ((ids, now) in listOf(
            listOf("open") to 20 * 60,
            listOf("open") to 23 * 60,
            listOf("open") to 60,
            listOf("results") to 10 * 60,
            listOf("inactive") to 10 * 60,
            listOf("special") to 10 * 60,
            listOf("missing") to 10 * 60,
            emptyList<String>() to 10 * 60,
            listOf("open", "results") to 10 * 60,
        )) {
            val error = assertThrows(StoreException::class.java) { requireOpenSaleDraws(ids, draws, now) }
            assertEquals(CLOSED_DRAW_SALE_MESSAGE, error.message)
        }
    }

    @Test
    fun legacyTicketsRepeatTheirEntriesForEveryDraw() {
        val legacy = Ticket(id = "t", drawIds = listOf("a", "b"), drawNames = listOf("A"), entries = listOf(chance("12", 1.0), chance("34", 0.5)))
        val groups = normalizeTicketDrawEntries(legacy)
        assertEquals(listOf("a", "b"), groups.map { it.drawId })
        assertEquals(listOf("A", "Sorteo"), groups.map { it.drawName })
        assertEquals(listOf(1.5, 1.5), groups.map { it.subtotal })
        assertEquals(legacy.entries, groups[1].entries)
        assertTrue(normalizeTicketDrawEntries(Ticket(id = "empty", drawIds = listOf("a"))).isEmpty())
    }

    @Test
    fun existingDrawEntriesAreReturnedUnchanged() {
        val ticket = twoDrawTicket()
        assertSame(ticket.drawEntries, normalizeTicketDrawEntries(ticket))
    }

    @Test
    fun flatEntriesMergeTheSamePlayAcrossDraws() {
        val flat = getTicketFlatEntries(twoDrawTicket())
        assertEquals(listOf("12", "3412"), flat.map { it.number })
        assertEquals(3.0, flat[0].amount, 1e-9)
        assertEquals(3.0, flat[0].pieces, 1e-9)
        assertEquals(1.5, getTicketSubtotalForDraw(twoDrawTicket(), "a"), 1e-9)
        assertEquals(TicketEntryMode.MANUAL, getTicketEntryMode(twoDrawTicket()))
    }

    @Test
    fun buildsDrawGroupsFromTheSalesForm() {
        val groups = buildDrawEntries(listOf("a", "b"), listOf("A", ""), mapOf("a" to listOf(chance("12", 0.25), chance("13", 0.5))))
        assertEquals(0.75, groups[0].subtotal, 1e-9)
        assertEquals("Sorteo", groups[1].drawName)
        assertTrue(groups[1].entries.isEmpty())
    }

    @Test
    fun newTicketsGetTotalsCommissionAndSeller() {
        val saved = prepareNewTicket(twoDrawTicket(), seller, "uid-1", 1_000L)
        assertEquals(3.5, saved.total, 1e-9)
        assertEquals(0.35, saved.commission, 1e-9)
        assertEquals(0.1, saved.commissionRateApplied!!, 1e-9)
        assertEquals("SELL01", saved.sellerId)
        assertEquals("uid-1", saved.userId)
        assertEquals("a", saved.drawId)
        assertEquals(1_000L, saved.timestamp)
        assertEquals(listOf(GameType.CHANCE, GameType.PALE), saved.entryTypes)
        assertEquals(listOf("12", "3412"), saved.entries.map { it.number })
        assertEquals(3.0, saved.entries[0].amount, 1e-9)
        assertEquals(false, saved.hasResults)
        assertEquals(false, saved.isWinner)
    }

    @Test
    fun updatingATicketOnlyReplacesTheEditedDraws() {
        val existing = prepareNewTicket(twoDrawTicket(), seller, "uid-1", 1_000L)
        val edited = existing.copy(
            customerName = "Pedro",
            drawEntries = listOf(DrawEntryGroup("a", "A", listOf(chance("55", 3.0)), 3.0)),
        )
        val updated = prepareUpdatedTicket(existing, edited, listOf("a"), drawMap, settings, fallbackRate = 0.2)
        assertEquals(listOf("a", "b"), updated.drawIds)
        assertEquals(listOf("55", "12"), updated.entries.map { it.number })
        assertEquals(5.0, updated.total, 1e-9)
        assertEquals(0.5, updated.commission, 1e-9)
        assertEquals("Pedro", updated.customerName)
        assertEquals(0.0, updated.totalPrize!!, 1e-9)
        assertEquals(true, updated.hasResults)
    }

    @Test
    fun chanceEditPreservesOtherHistoricalPlays() {
        val existing = prepareNewTicket(twoDrawTicket(), seller, "uid-1", 1_000L)
        val edited = existing.copy(
            drawIds = listOf("b"),
            drawEntries = listOf(DrawEntryGroup("b", "B", listOf(chance("07", 4.0)), 4.0)),
        )
        validateSaleGroups(edited.drawIds, normalizeTicketDrawEntries(edited))
        val updated = prepareUpdatedTicket(existing, edited, edited.drawIds, drawMap, settings, 0.2)

        assertEquals(listOf("a", "b"), updated.drawIds)
        assertEquals(getEntriesForDraw(existing, "a"), getEntriesForDraw(updated, "a"))
        assertEquals(listOf(chance("07", 4.0)), getEntriesForDraw(updated, "b"))
        assertEquals(5.5, updated.total, 1e-9)
        assertEquals(0.55, updated.commission, 1e-9)
    }

    @Test
    fun updatingCanDropAnEditedDrawButNotAllOfThem() {
        val existing = prepareNewTicket(twoDrawTicket(), seller, "uid-1", 1_000L)
        val withoutA = existing.copy(drawEntries = listOf(existing.drawEntries!![1]))
        val updated = prepareUpdatedTicket(existing, withoutA, listOf("a"), drawMap, settings, 0.2)
        assertEquals(listOf("b"), updated.drawIds)
        assertEquals(2.0, updated.total, 1e-9)

        val empty = existing.copy(drawEntries = emptyList(), entries = emptyList())
        val error = assertThrows(StoreException::class.java) {
            prepareUpdatedTicket(existing, empty, listOf("a", "b"), drawMap, settings, 0.2)
        }
        assertEquals("El ticket debe conservar al menos un sorteo.", error.message)
    }

    @Test
    fun removingSomeDrawsKeepsTheRestOfTheTicket() {
        val ticket = prepareNewTicket(twoDrawTicket(), seller, "uid-1", 1_000L)
        val removal = prepareTicketDrawRemoval(ticket, listOf("a"), drawMap, settings, 0.2)
        assertFalse(removal.deleted)
        assertEquals(listOf("a"), removal.removedDrawIds)
        assertEquals(listOf("b"), removal.preservedDrawIds)
        assertEquals(2.0, removal.ticket.total, 1e-9)
        assertEquals(0.2, removal.ticket.commission, 1e-9)
        assertEquals("b", removal.ticket.drawId)
        assertEquals(listOf(GameType.CHANCE), removal.ticket.entryTypes)
    }

    @Test
    fun removingEveryDrawDeletesTheTicket() {
        val ticket = prepareNewTicket(twoDrawTicket(), seller, "uid-1", 1_000L)
        val removal = prepareTicketDrawRemoval(ticket, null, drawMap, settings, 0.2)
        assertTrue(removal.deleted)
        assertEquals(listOf("a", "b"), removal.removedDrawIds)

        val error = assertThrows(StoreException::class.java) {
            prepareTicketDrawRemoval(ticket, listOf("zzz"), drawMap, settings, 0.2)
        }
        assertEquals("No hay jugadas para borrar.", error.message)
    }

    @Test
    fun recalculationSetsPrizesStatusAndTotals() {
        val ticket = Ticket(
            id = "t",
            drawIds = listOf("a", "b"),
            drawEntries = listOf(
                DrawEntryGroup("a", "A", listOf(chance("12", 1.0), chance("99", 1.0)), 2.0),
                DrawEntryGroup("b", "B", listOf(chance("12", 1.0)), 1.0),
            ),
        )
        val result = recalculateTicketPrizes(ticket, drawMap, settings)
        assertEquals(60.0, result.totalPrize!!, 1e-9)
        assertEquals(true, result.isWinner)
        assertEquals(true, result.hasResults)
        val groupA = result.drawEntries!![0].entries
        assertEquals(listOf("winner", "loser"), groupA.map { it.status })
        assertEquals("1er", groupA[0].winningPosition)
        assertEquals("pending", result.drawEntries!![1].entries[0].status)
        assertEquals(60.0, result.entries.first { it.number == "12" }.prize!!, 1e-9)

        val noResults = recalculateTicketPrizes(ticket, mapOf("a" to drawA.copy(results = null), "b" to drawB), settings)
        assertEquals(0.0, noResults.totalPrize!!, 1e-9)
        assertEquals(false, noResults.isWinner)
        assertEquals(false, noResults.hasResults)
    }
}
