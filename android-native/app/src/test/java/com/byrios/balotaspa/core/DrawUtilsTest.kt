package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of src/utils/drawAvailability.test.ts plus result validation rules of drawUtils.ts. */
class DrawUtilsTest {
    private val draws = listOf(
        Draw(id = "legacy"),
        Draw(id = "normal", drawType = "normal"),
        Draw(id = "special", drawType = "special"),
    )

    @Test
    fun legacyAndNormalDrawsAreRegular() {
        assertEquals(listOf("legacy", "normal"), draws.filter { isRegularDraw(it) }.map { it.id })
        assertTrue(areRegularDrawIds(listOf("legacy", "normal"), draws))
        assertFalse(areRegularDrawIds(listOf("normal", "special"), draws))
        assertFalse(areRegularDrawIds(listOf("missing"), draws))
    }

    @Test
    fun completeResultsNeedEveryPrizeWithTheRightDigits() {
        val regular = Draw(id = "r", digitsMode = 4)
        assertTrue(hasCompleteDrawResults(regular.copy(results = listOf("1234", "5678", "9012"))))
        assertFalse(hasCompleteDrawResults(regular.copy(results = listOf("1234", "5678"))))
        assertFalse(hasCompleteDrawResults(regular.copy(results = listOf("1234", "567", "9012"))))

        val special = Draw(
            id = "s",
            drawType = "special",
            prizeCount = 2,
            digitsMode = 2,
            specialPrizeRules = listOf(SpecialPrizeRule(resultDigits = 5), null),
        )
        assertEquals(5, getDrawPrizeDigits(special, 0))
        assertEquals(2, getDrawPrizeDigits(special, 1))
        assertTrue(hasCompleteDrawResults(special.copy(results = listOf("12345", "67"))))
        assertEquals(10, getDrawPrizeCount(special.copy(prizeCount = 25)))
        assertEquals(3, getDrawPrizeCount(regular.copy(prizeCount = 5)))
    }

    @Test
    fun resultDigitsFollowTheSpecialSegments() {
        val special = Draw(
            id = "s",
            drawType = "special",
            chanceMatchPosition = "first",
            specialPrizeRules = listOf(SpecialPrizeRule(billeteSegment = "first"), SpecialPrizeRule(chanceSegment = "last")),
        )
        assertEquals("12", getResultDigitsForPlay(special, "12345", 2, PlayKind.CHANCE, 0))
        assertEquals("45", getResultDigitsForPlay(special, "12345", 2, PlayKind.CHANCE, 1))
        assertEquals("1234", getResultDigitsForPlay(special, "12345", 4, PlayKind.BILLETE, 0))
        assertEquals("2345", getResultDigitsForPlay(special, "12345", 4, PlayKind.BILLETE, 1))
        assertEquals("45", getResultDigitsForPlay(Draw(id = "r", chanceMatchPosition = "first"), "12345", 2, PlayKind.CHANCE))
    }
}
