package com.byrios.balotaspa.core

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BusinessDateTest {
    private fun ms(iso: String): Long = Instant.parse(iso).toEpochMilli()

    @Test
    fun businessDayStartsAtTwoAmInPanama() {
        assertEquals("2026-03-04", getBusinessDate(ms("2026-03-05T06:59:59Z")))
        assertEquals("2026-03-05", getBusinessDate(ms("2026-03-05T07:00:00Z")))
        assertEquals("2026-03-05", getBusinessDateForTimestamp(ms("2026-03-06T04:59:00Z")))
    }

    @Test
    fun businessDayStartIsSevenUtcOfTheBusinessDate() {
        assertEquals(ms("2026-03-05T07:00:00Z"), getBusinessDayStart(ms("2026-03-05T18:00:00Z")))
        assertEquals(ms("2026-03-04T07:00:00Z"), getBusinessDayStart(ms("2026-03-05T06:30:00Z")))
    }

    @Test
    fun currentMinutesUsePanamaTime() {
        assertEquals(13 * 60 + 30, getCurrentTimeMinutes(ms("2026-03-05T18:30:00Z")))
        assertEquals(30, getCurrentTimeMinutes(ms("2026-03-06T05:30:00Z")))
    }

    @Test
    fun drawsCloseByBusinessMinutes() {
        assertFalse(hasDrawClosedByTime(780, nowMinutes = 779))
        assertTrue(hasDrawClosedByTime(780, nowMinutes = 780))
        assertFalse(hasDrawClosedByTime(null, nowMinutes = 1439))
        // A draw closing at 00:30 belongs to the end of the business day.
        assertFalse(hasDrawClosedByTime(30, nowMinutes = 23 * 60))
        assertTrue(hasDrawClosedByTime(30, nowMinutes = 60))
        assertFalse(hasDrawClosedByTime(13 * 60, nowMinutes = 3 * 60))
    }

    @Test
    fun drawStatusIsClosedWithResultsOrAfterCloseTime() {
        val draw = Draw(id = "d", closeTimeSort = 780)
        assertEquals(DrawStatus.OPEN, getDrawStatus(draw, nowMinutes = 700))
        assertEquals(DrawStatus.CLOSED, getDrawStatus(draw, nowMinutes = 800))
        assertEquals(DrawStatus.CLOSED, getDrawStatus(draw.copy(results = listOf("12")), nowMinutes = 700))
    }

    @Test
    fun sortsDrawsByDistanceFromNow() {
        val draws = listOf(
            Draw(id = "morning", drawTime = "10:00", drawTimeSort = 600),
            Draw(id = "night", drawTime = "20:00", drawTimeSort = 1200),
            Draw(id = "none"),
            Draw(id = "afternoon", drawTime = "14:00"),
        )
        assertEquals(listOf("afternoon", "night", "morning", "none"), sortDrawsByTime(draws, nowMinutes = 780).map { it.id })
        assertEquals(listOf("morning", "afternoon", "night", "none"), sortDrawsChronologically(draws).map { it.id })
    }

    @Test
    fun findsTheNearestOpenDraw() {
        val draws = listOf(
            Draw(id = "late", closeTimeSort = 1190),
            Draw(id = "soon", closeTimeSort = 830),
            Draw(id = "closed", closeTimeSort = 700),
            Draw(id = "done", closeTimeSort = 800, results = listOf("12", "34", "56")),
        )
        assertEquals("soon", getNearestOpenDrawId(draws, nowMinutes = 780))
        assertNull(getNearestOpenDrawId(draws, nowMinutes = 1195))
        assertEquals(
            listOf("soon", "closed", "done", "late"),
            sortDrawsByActivity(draws, nowMinutes = 780).map { it.id },
        )
    }
}
