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
    fun resultsOfAPreviousBusinessDayAreStale() {
        val dayStart = java.time.Instant.parse("2026-03-10T07:00:00Z").toEpochMilli()
        val draw = Draw(id = "d", results = listOf("12", "34", "56"))

        assertTrue(draw.copy(resultsEnteredAt = dayStart - 1).hasStaleResults("2026-03-10"))
        assertFalse(draw.copy(resultsEnteredAt = dayStart).hasStaleResults("2026-03-10"))
        assertFalse(draw.copy(resultsEnteredAt = dayStart + 3_600_000).hasStaleResults("2026-03-10"))
        assertTrue(draw.copy(resultsEnteredAt = dayStart).hasStaleResults("2026-03-11"))
    }

    @Test
    fun resultsWithoutDateOrWithoutValuesAreNeverStale() {
        val old = java.time.Instant.parse("2026-01-01T12:00:00Z").toEpochMilli()

        assertFalse(Draw(id = "d", results = listOf("12", "34", "56")).hasStaleResults("2026-03-10"))
        assertFalse(Draw(id = "d", results = emptyList(), resultsEnteredAt = old).hasStaleResults("2026-03-10"))
        assertFalse(Draw(id = "d", results = null, resultsEnteredAt = old).hasStaleResults("2026-03-10"))
    }

    @Test
    fun staleResultsAreHiddenButTodaysAreKept() {
        val dayStart = java.time.Instant.parse("2026-03-10T07:00:00Z").toEpochMilli()
        val stale = Draw(id = "d", results = listOf("12", "34", "56"), resultsEnteredAt = dayStart - 1)
        val fresh = stale.copy(resultsEnteredAt = dayStart)

        assertEquals(stale.copy(results = null, resultsEnteredAt = null), stale.withoutStaleResults("2026-03-10"))
        assertTrue(fresh === fresh.withoutStaleResults("2026-03-10"))
        assertEquals(DrawStatus.OPEN, getDrawStatus(stale.withoutStaleResults("2026-03-10"), nowMinutes = 600))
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
