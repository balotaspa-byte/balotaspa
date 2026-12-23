package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BetLimitsTest {
    private val paleKey = betKey("d1", GameType.PALE, "12-34")

    @Test
    fun buildsRequestsOnlyForLimitedPlaysMergingPaleOrder() {
        val entryMap = mapOf(
            "d1" to listOf(
                Entry("3412", 1.0, 1.0, GameType.PALE),
                Entry("1234", 0.5, 1.0, GameType.PALE),
                Entry("12", 1.0, 1.0, GameType.CHANCE),
                Entry("1234", 2.0, 2.0, GameType.BILLETE),
            ),
            "d2" to listOf(Entry("12-34", 0.25, 1.0, GameType.PALE)),
            "ignored" to listOf(Entry("5678", 1.0, 1.0, GameType.BILLETE)),
        )
        assertEquals(
            listOf(
                BetLimitRequest("d1", GameType.PALE, "12-34", 1.5),
                BetLimitRequest("d1", GameType.BILLETE, "1234", 2.0),
                BetLimitRequest("d2", GameType.PALE, "12-34", 0.25),
            ),
            buildBetLimitRequests(entryMap, listOf("d1", "d2")),
        )
    }

    @Test
    fun parsesRequestsAndRejectsInvalidPlays() {
        val parsed = parseRequestedBets(
            listOf(BetLimitRequest("d1", GameType.PALE, "3412", 1.0), BetLimitRequest("d1", GameType.PALE, "1234", 0.5)),
        )
        assertEquals(mapOf(paleKey to 1.5), parsed)

        listOf(
            BetLimitRequest("d1", GameType.PALE, "1234", 0.0),
            BetLimitRequest("d1", GameType.CHANCE, "12", 1.0),
            BetLimitRequest("", GameType.BILLETE, "1234", 1.0),
        ).forEach { invalid ->
            val error = assertThrows(StoreException::class.java) { parseRequestedBets(listOf(invalid)) }
            assertEquals("Una jugada no tiene datos válidos.", error.message)
        }
    }

    @Test
    fun enforcesTheLimitPerCombinationAndDraw() {
        val rejected = evaluateBetLimits(mapOf(paleKey to 1.5), mapOf(paleKey to 4.0))
        assertFalse(rejected.success)
        assertEquals("La combinación Palé 12-34 alcanzó el límite permitido de \$5.00 en este sorteo.", rejected.message)

        assertTrue(evaluateBetLimits(mapOf(paleKey to 1.5), mapOf(paleKey to 3.5)).success)
        assertFalse(evaluateBetLimits(mapOf(paleKey to 0.01), mapOf(paleKey to 5.0)).success)
        assertTrue(evaluateBetLimits(mapOf(paleKey to 1.5), mapOf(paleKey to 4.0)) { 10.0 }.success)

        val billete = evaluateBetLimits(mapOf(betKey("d1", GameType.BILLETE, "1234") to 6.0), emptyMap())
        assertEquals("La combinación Billete 1234 alcanzó el límite permitido de \$5.00 en este sorteo.", billete.message)
    }

    @Test
    fun sumsSoldPlaysOfTheBusinessDayAfterTheCutoff() {
        val ts = Instant.parse("2026-03-05T12:00:00Z").toEpochMilli()
        val grouped = Ticket(
            id = "t1",
            timestamp = ts,
            drawIds = listOf("d1"),
            drawEntries = listOf(
                DrawEntryGroup("d1", "D1", listOf(Entry("3412", 1.0, 1.0, GameType.PALE), Entry("12", 1.0, 1.0, GameType.CHANCE)), 2.0),
            ),
        )
        val legacy = Ticket(
            id = "t2",
            timestamp = ts + 1_000,
            drawIds = listOf("d1", "d2"),
            entries = listOf(Entry("1234", 2.0, 2.0, GameType.BILLETE), Entry("1234", 0.5, 1.0, GameType.PALE)),
        )
        val beforeCutoff = grouped.copy(id = "t3", timestamp = ts - 10_000)
        val otherDay = grouped.copy(id = "t4", timestamp = Instant.parse("2026-03-06T12:00:00Z").toEpochMilli())

        val totals = totalsFromTickets(listOf(grouped, legacy, beforeCutoff, otherDay), "2026-03-05", ts - 1)
        assertEquals(
            mapOf(
                paleKey to 1.5,
                betKey("d1", GameType.BILLETE, "1234") to 2.0,
                betKey("d2", GameType.BILLETE, "1234") to 2.0,
                betKey("d2", GameType.PALE, "12-34") to 0.5,
            ),
            totals,
        )
    }

    private val saleTs = Instant.parse("2026-03-05T12:00:00Z").toEpochMilli()

    private fun chance(number: String, pieces: Double) = Entry(number, pieces, pieces, GameType.CHANCE)

    private fun usage(vararg pieces: Pair<String, Double>) = SaleUsage(mapOf(*pieces))

    private fun chanceTicket(id: String, userId: String, vararg entries: Entry, timestamp: Long = saleTs) = Ticket(
        id = id,
        userId = userId,
        drawIds = listOf("d1"),
        drawEntries = listOf(DrawEntryGroup("d1", "D1", entries.toList(), entries.sumOf { it.amount })),
        timestamp = timestamp,
    )

    @Test
    fun saleLimitsBlockNumbersAndTotalsButAlwaysAllowReductions() {
        val seller = SaleLimits(perNumber = 10.0, total = 20.0)
        fun check(proposed: SaleUsage, used: SaleUsage, previous: SaleUsage = SaleUsage()) =
            evaluateSaleLimits(proposed, previous, used, seller, SaleUsage(), SaleLimits())

        assertTrue(check(usage("07" to 3.0), usage("07" to 7.0)).success)
        assertEquals(
            "Al número 07 solo le quedan 3 piezas disponibles (límite por vendedor: 10 piezas).",
            check(usage("07" to 5.0), usage("07" to 7.0)).message,
        )
        assertEquals(
            "El número 07 está bloqueado: alcanzó el límite por vendedor de 10 piezas en este sorteo.",
            check(usage("07" to 1.0), usage("07" to 10.0)).message,
        )
        assertEquals(
            "Solo quedan 2 piezas disponibles en este sorteo (límite por vendedor: 20 piezas).",
            check(usage("08" to 5.0), usage("07" to 9.0, "09" to 9.0)).message,
        )
        assertEquals(
            "Ventas bloqueadas: se alcanzó el límite por vendedor de 20 piezas en este sorteo.",
            check(usage("08" to 1.0), usage("07" to 10.0, "09" to 10.0)).message,
        )
        assertTrue(check(usage("07" to 8.0), usage("07" to 5.0, "09" to 10.0), previous = usage("07" to 12.0)).success)

        val shared = evaluateSaleLimits(
            usage("07" to 2.0), SaleUsage(), SaleUsage(), seller, usage("07" to 49.0), SaleLimits(perNumber = 50.0),
        )
        assertEquals("Al número 07 solo le queda 1 pieza disponible (límite general: 50 piezas).", shared.message)
    }

    @Test
    fun availablePiecesUsesTheStrictestActiveLimit() {
        assertNull(availableSalePieces("07", usage("07" to 99.0), SaleLimits(), usage("07" to 99.0), SaleLimits()))
        assertEquals(
            1.0,
            availableSalePieces(
                "07",
                usage("07" to 4.0, "08" to 14.0),
                SaleLimits(perNumber = 10.0, total = 20.0),
                usage("07" to 49.0),
                SaleLimits(perNumber = 50.0),
            )!!,
            0.0,
        )
        assertEquals(0.0, availableSalePieces("07", usage("07" to 12.0), SaleLimits(perNumber = 10.0), SaleUsage(), SaleLimits())!!, 0.0)
    }

    @Test
    fun userLimitsOverrideTheDefaultAndZeroDisablesIt() {
        val settings = saleLimitSettingsFromMap(
            mapOf("perSeller" to mapOf("perNumber" to 10L, "total" to -5L), "shared" to mapOf("total" to 300.0)),
        )
        assertEquals(SaleLimitSettings(SaleLimits(10.0, 0.0), SaleLimits(0.0, 300.0)), settings)
        assertEquals(SaleLimits(10.0, 0.0), sellerSaleLimits(settings, null))

        val own = userSaleLimitsFromMap(mapOf("perNumber" to 0L, "total" to 50L))
        assertEquals(UserSaleLimits(perNumber = 0.0, total = 50.0), own)
        assertEquals(SaleLimits(0.0, 50.0), sellerSaleLimits(settings, own))
        assertEquals(SaleLimits(10.0, 7.0), sellerSaleLimits(settings, userSaleLimitsFromMap(mapOf("total" to 7L))))
        assertNull(userSaleLimitsFromMap(mapOf("perNumber" to -1L)))
    }

    @Test
    fun individualPerNumberCapOnlyCountsThatUsersSalesAndAppliesSeparatelyToEachNumber() {
        val tickets = listOf(
            chanceTicket("own", "seller-a", chance("07", 4.0)),
            chanceTicket("other-user", "seller-b", chance("07", 20.0)),
        )
        val used = saleUsageFromTickets(tickets, "d1", "2026-03-05", "seller-a")
        val cap = sellerSaleLimits(SaleLimitSettings(), UserSaleLimits(perNumber = 5.0))

        assertTrue(evaluateSaleLimits(usage("07" to 1.0, "08" to 5.0), SaleUsage(), used, cap, SaleUsage(), SaleLimits()).success)
        assertEquals(
            "Al número 07 solo le queda 1 pieza disponible (límite por vendedor: 5 piezas).",
            evaluateSaleLimits(usage("07" to 2.0), SaleUsage(), used, cap, SaleUsage(), SaleLimits()).message,
        )

        val unlimited = sellerSaleLimits(SaleLimitSettings(), UserSaleLimits(perNumber = 0.0))
        assertTrue(evaluateSaleLimits(usage("07" to 100.0), SaleUsage(), used, unlimited, SaleUsage(), SaleLimits()).success)
    }

    @Test
    fun saleUsageCountsChanceTicketsOfTheBusinessDay() {
        val tickets = listOf(
            chanceTicket("a1", "a", chance("07", 2.0), chance("08", 1.0), Entry("1234", 1.0, 1.0, GameType.BILLETE)),
            chanceTicket("a2", "a", chance("07", 3.0)),
            chanceTicket("b1", "b", chance("07", 4.0)),
            chanceTicket("a-old", "a", chance("07", 9.0), timestamp = saleTs - 86_400_000),
        )
        assertEquals(usage("07" to 5.0, "08" to 1.0), saleUsageFromTickets(tickets, "d1", "2026-03-05", "a"))
        assertEquals(usage("07" to 9.0, "08" to 1.0), saleUsageFromTickets(tickets, "d1", "2026-03-05"))
        assertEquals(usage("07" to 7.0), saleUsageFromTickets(tickets, "d1", "2026-03-05", excludedTicketId = "a1"))
        assertEquals(SaleUsage(), saleUsageFromTickets(tickets, "d2", "2026-03-05"))
    }

    @Test
    fun counterDeltasFollowCreateEditAndDelete() {
        val original = chanceTicket("t1", "a", chance("07", 2.0), chance("08", 1.0))
        val edited = chanceTicket("t1", "a", chance("07", 5.0))

        assertEquals(
            listOf(SaleCounterDelta("d1", "2026-03-05", usage("07" to 2.0, "08" to 1.0))),
            saleCounterDeltas(null, original),
        )
        assertEquals(
            listOf(SaleCounterDelta("d1", "2026-03-05", usage("07" to 3.0, "08" to -1.0))),
            saleCounterDeltas(original, edited),
        )
        assertEquals(
            listOf(SaleCounterDelta("d1", "2026-03-05", usage("07" to -2.0, "08" to -1.0))),
            saleCounterDeltas(original, null),
        )
        assertTrue(saleCounterDeltas(original, original).isEmpty())
        assertEquals("d1_2026-03-05", saleCounterDeltas(null, original).single().counterId)

        val counter = saleUsageFromCounter(mapOf("numbers" to mapOf("07" to 3L, "08" to -2L, "09" to null)))
        assertEquals(usage("07" to 3.0), counter)
    }
}
