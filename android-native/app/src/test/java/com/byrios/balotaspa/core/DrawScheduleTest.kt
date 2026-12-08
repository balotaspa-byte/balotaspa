package com.byrios.balotaspa.core

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DrawScheduleTest {
    private val first = LocalDate.parse("2026-03-09").toEpochDay()
    private val second = first + 4
    private val draw = Draw("draw", closeTimeSort = 18 * 60, scheduleDays = listOf(first, second),
        scheduleStart = panamaMidnight(first - 5))

    @Test fun keepsAdvanceSalesUntilEndOfDrawDayThenStartsEmpty() {
        val midnight = Instant.parse("2026-03-10T05:00:00Z").toEpochMilli()
        val advance = Ticket("one", userId = "seller", drawIds = listOf(draw.id), drawDay = first,
            timestamp = panamaMidnight(first - 3), entries = listOf(Entry("07", 2.0, 2.0, GameType.CHANCE)))
        val late = advance.copy(id = "two", timestamp = panamaMidnight(first), userId = "other")
        for (now in listOf(advance.timestamp, panamaMidnight(first - 1), late.timestamp, midnight - 1)) {
            val window = salesWindow(listOf(draw), now)!!
            assertEquals(first, window.day)
            assertEquals(advance, window.include(advance))
        }
        val accumulated = listOf(advance, late)
        assertEquals(4.0, saleUsageFromTickets(accumulated, draw.id, "2026-03-09").total, 0.0)
        assertEquals(2.0, saleUsageFromTickets(accumulated, draw.id, "2026-03-09", "seller").total, 0.0)
        assertEquals(first, ticketFromMap(advance.id, advance.toFirestore())!!.drawDay)
        val next = salesWindow(listOf(draw), midnight)!!
        assertEquals(second, next.day)
        assertNull(next.include(advance))
        assertNull(next.include(late))
        assertNotNull(next.include(advance.copy(timestamp = midnight, drawDay = second)))
        assertNull(salesWindow(listOf(draw), panamaMidnight(second + 1)))
    }

    @Test fun closesExactlyAtTheScheduledTimeAndDoesNotReuseResults() {
        assertFalse(hasDrawClosedByTime(draw, 23 * 60 + 59, first - 1))
        assertFalse(hasDrawClosedByTime(draw, 18 * 60 - 1, first))
        assertTrue(hasDrawClosedByTime(draw, 18 * 60, first))
        assertFalse(hasDrawClosedByTime(draw, 0, first + 1))
        assertTrue(hasDrawClosedByTime(draw, 0, second + 1))
        val completed = draw.copy(results = listOf("07", "08", "09"), resultDay = first)
        assertFalse(completed.hasStaleResults(today = first))
        assertTrue(completed.hasStaleResults(today = first + 1))
        val laterTicket = Ticket("t", drawIds = listOf(draw.id), drawDay = second,
            entries = listOf(Entry("07", 1.0, 1.0, GameType.CHANCE)))
        assertEquals(false, recalculateTicketPrizes(laterTicket, mapOf(draw.id to completed), AppSettings()).hasResults)
    }

    @Test fun preservesActiveDateAndAcceptsUpToFiveDistinctUpcomingDates() {
        validateSchedule((first..first + 4).toList(), draw, first - 1)
        for (days in listOf(emptyList(), listOf(first, first), listOf(first - 2), listOf(second), (first..first + 5).toList())) {
            assertThrows(StoreException::class.java) { validateSchedule(days, draw, first - 1) }
        }
    }

    @Test fun transferMovesTheActiveDateWithoutChangingItsSalesWindow() {
        val today = first - 1
        val plan = planSalesDateTransfer(draw, first, first + 2, today)
        assertEquals(listOf(first + 2, second), plan.scheduleDays)
        assertEquals(draw.windowFor(first).start, plan.scheduleStart)

        val merged = planSalesDateTransfer(draw, first, second, today)
        assertEquals(listOf(second), merged.scheduleDays)
        assertEquals(draw.windowFor(first).start, merged.scheduleStart)
    }

    @Test fun transferCannotMoveSalesBackwardsOrPastTheNextScheduledDate() {
        assertThrows(StoreException::class.java) {
            planSalesDateTransfer(draw, first, first - 1, first - 1)
        }
        assertThrows(StoreException::class.java) {
            planSalesDateTransfer(draw, first, second + 1, first - 1)
        }
        assertThrows(StoreException::class.java) {
            planSalesDateTransfer(draw, first, second, second + 1)
        }
    }

    @Test fun aPendingTransferCanFinishAfterItsTargetDateHasPassed() {
        val plan = planSalesDateTransfer(draw, first, first + 2, second, allowPastTarget = true)
        assertEquals(listOf(first + 2, second), plan.scheduleDays)
        assertEquals(draw.windowFor(first).start, plan.scheduleStart)
    }

    @Test fun pendingDrawIsSelectableWithoutSalesButPublishingWaitsUntilItsClosingMinute() {
        val close = panamaMidnight(first) + 18 * 60 * 60_000L
        for (time in listOf(panamaMidnight(first - 2), close - 1, close, panamaMidnight(first + 1))) {
            assertTrue(draw.isPendingForResults(emptyList(), panamaDay(time)))
            assertEquals(time == close, draw.canRecordResults(time))
        }
        assertFalse(draw.isPendingForResults(emptyList(), second + 1))
        assertFalse(draw.copy(isActive = false).isPendingForResults(emptyList(), first))
        assertFalse(draw.copy(results = listOf("07", "08", "09")).isPendingForResults(emptyList(), first))
    }
}
