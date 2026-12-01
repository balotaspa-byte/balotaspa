package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrizeCalculatorTest {
    private val settings = AppSettings()
    private val twoDigitDraw = Draw(id = "d2", digitsMode = 2, results = listOf("12", "34", "56"))
    private val fourDigitDraw = Draw(id = "d4", digitsMode = 4, results = listOf("1234", "5678", "9012"))

    private fun chance(number: String, pieces: Double) = Entry(number, pieces * 0.25, pieces, GameType.CHANCE)
    private fun pale(number: String, amount: Double) = Entry(number, amount, 1.0, GameType.PALE)
    private fun billete(number: String, pieces: Double) = Entry(number, pieces, pieces, GameType.BILLETE)

    private fun assertPrize(expected: Double, position: String?, result: PrizeResult) {
        assertEquals(expected, result.prize, 1e-9)
        assertEquals(position, result.winningPosition)
    }

    @Test
    fun chancePaysSixtyEightAndFourPerPiece() {
        assertPrize(60.0, "1er", calculateEntryPrize(chance("12", 1.0), twoDigitDraw, settings))
        assertPrize(16.0, "2do", calculateEntryPrize(chance("34", 2.0), twoDigitDraw, settings))
        assertPrize(12.0, "3er", calculateEntryPrize(chance("56", 3.0), twoDigitDraw, settings))
        assertPrize(0.0, null, calculateEntryPrize(chance("99", 1.0), twoDigitDraw, settings))
    }

    @Test
    fun chanceUsesTheLastTwoDigitsOfFourDigitResults() {
        assertPrize(60.0, "1er", calculateEntryPrize(chance("34", 1.0), fourDigitDraw, settings))
        assertPrize(8.0, "2do", calculateEntryPrize(chance("78", 1.0), fourDigitDraw, settings))
    }

    @Test
    fun chanceUsesThePayoutsOfTheSelectedPrice() {
        val custom = settings.copy(
            chancePrices = settings.chancePrices + ChancePrice("cheap", "Barato", 0.2, null, ChancePayouts(14.0, 3.0, 2.0)),
        )
        val entry = chance("12", 2.0).copy(priceId = "cheap")
        assertPrize(28.0, "1er", calculateEntryPrize(entry, twoDigitDraw, custom))
    }

    @Test
    fun incompleteResultsPayNothing() {
        val draw = twoDigitDraw.copy(results = listOf("12", "34"))
        assertPrize(0.0, null, calculateEntryPrize(chance("12", 1.0), draw, settings))
        assertPrize(0.0, null, calculateEntryPrize(chance("12", 1.0), twoDigitDraw.copy(results = null), settings))
    }

    @Test
    fun palePaysPerAmountForEachPairOfPrizes() {
        assertPrize(1000.0, "1er + 2do", calculateEntryPrize(pale("3412", 1.0), twoDigitDraw, settings))
        assertPrize(1000.0, "1er + 3er", calculateEntryPrize(pale("12-56", 1.0), twoDigitDraw, settings))
        assertPrize(100.0, "2do + 3er", calculateEntryPrize(pale("5634", 0.5), twoDigitDraw, settings))
        assertPrize(0.0, null, calculateEntryPrize(pale("1299", 1.0), twoDigitDraw, settings))
    }

    @Test
    fun billeteOnlyPaysInFourDigitDraws() {
        assertPrize(0.0, null, calculateEntryPrize(billete("1234", 1.0), twoDigitDraw, settings))
    }

    @Test
    fun billetePaysExactPrefixAndSuffixMatches() {
        assertPrize(2000.0, "1er", calculateEntryPrize(billete("1234", 1.0), fourDigitDraw, settings))
        assertPrize(100.0, "1er", calculateEntryPrize(billete("1239", 2.0), fourDigitDraw, settings))
        assertPrize(3.0, "1er", calculateEntryPrize(billete("1299", 1.0), fourDigitDraw, settings))
        assertPrize(4.0, "2do", calculateEntryPrize(billete("0078", 2.0), fourDigitDraw, settings))
        assertPrize(0.0, null, calculateEntryPrize(billete("4444", 1.0), fourDigitDraw, settings))
    }

    @Test
    fun billeteLastDigitOnlyAppliesToTheFirstPrize() {
        val table = settings.billete.payouts
        val custom = settings.copy(
            billete = settings.billete.copy(payouts = table.copy(firstPrize = table.firstPrize.copy(lastDigit = 1.0))),
        )
        assertPrize(2.0, "1er", calculateEntryPrize(billete("9994", 2.0), fourDigitDraw, custom))
        assertPrize(0.0, null, calculateEntryPrize(billete("9994", 2.0), fourDigitDraw, settings))
    }

    @Test
    fun specialDrawChanceUsesRulesAndCustomPayouts() {
        val draw = Draw(
            id = "s",
            drawType = "special",
            prizeCount = 2,
            digitsMode = 4,
            results = listOf("1234", "5678"),
            specialPrizeRules = listOf(
                SpecialPrizeRule(resultDigits = 4, chanceEnabled = true, chanceSegment = "first", chancePayoutPerPiece = 50.0),
                SpecialPrizeRule(resultDigits = 4, chanceEnabled = false),
            ),
        )
        assertPrize(100.0, "1er", calculateEntryPrize(chance("12", 2.0), draw, settings))
        assertPrize(0.0, null, calculateEntryPrize(chance("34", 1.0), draw, settings))
        assertPrize(0.0, null, calculateEntryPrize(chance("78", 1.0), draw, settings))
    }

    @Test
    fun specialDrawChanceWithoutRulesUsesSpecialPayouts() {
        val draw = Draw(
            id = "s",
            drawType = "special",
            prizeCount = 2,
            results = listOf("12", "34"),
            specialChancePayouts = listOf(70.0, 10.0),
        )
        assertPrize(10.0, "2do", calculateEntryPrize(chance("34", 1.0), draw, settings))
        val disabled = draw.copy(allowedSpecialBets = AllowedSpecialBets(chance = false))
        assertPrize(0.0, null, calculateEntryPrize(chance("34", 1.0), disabled, settings))
    }

    @Test
    fun specialDrawPaleUsesConfiguredPairs() {
        val draw = Draw(
            id = "s",
            drawType = "special",
            prizeCount = 3,
            results = listOf("12", "34", "56"),
            specialPalePairs = listOf(
                SpecialPalePairRule(0, 1, enabled = true, multiplier = 500.0),
                SpecialPalePairRule(1, 2, enabled = false, multiplier = 900.0),
            ),
        )
        assertPrize(1000.0, "1er + 2do", calculateEntryPrize(pale("3412", 2.0), draw, settings))
        assertPrize(0.0, null, calculateEntryPrize(pale("3456", 1.0), draw, settings))
    }

    @Test
    fun specialBilletePaysByMatchedPrefixOrSuffixDigits() {
        val draw = Draw(
            id = "s",
            drawType = "special",
            prizeCount = 1,
            results = listOf("12345"),
            specialBilleteDigits = 5,
            specialPrizeRules = listOf(
                SpecialPrizeRule(
                    resultDigits = 5,
                    billeteExtraEnabled = true,
                    billeteExtraPayouts = listOf(0.0, 0.0, 5.0, 50.0, 500.0, 5000.0),
                ),
            ),
        )
        val special = { number: String -> Entry(number, 1.0, 1.0, GameType.BILLETE_ESPECIAL) }
        assertPrize(5000.0, "1er", calculateEntryPrize(special("12345"), draw, settings))
        assertPrize(50.0, "1er", calculateEntryPrize(special("12399"), draw, settings))
        assertPrize(500.0, "1er", calculateEntryPrize(special("92345"), draw, settings))
        assertPrize(0.0, null, calculateEntryPrize(special("99999"), draw, settings))
        assertPrize(0.0, null, calculateEntryPrize(special("12345"), fourDigitDraw, settings))
    }

    @Test
    fun winningEntriesAreFlaggedPerDraw() {
        val ticket = Ticket(
            id = "t",
            drawIds = listOf("d2"),
            entries = listOf(chance("12", 1.0), chance("99", 1.0)),
        )
        val winners = getWinningEntriesForDraw(ticket, twoDigitDraw, settings)
        assertEquals(listOf("12"), winners.map { it.number })
        assertEquals("winner", winners.single().status)
        assertEquals(60.0, calculateTicketPayoutForDraw(ticket, twoDigitDraw, settings), 1e-9)
        assertNull(getWinningEntriesForDraw(ticket, fourDigitDraw, settings).firstOrNull())
    }
}
