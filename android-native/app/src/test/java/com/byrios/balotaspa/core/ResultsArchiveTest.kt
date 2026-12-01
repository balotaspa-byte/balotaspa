package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResultsArchiveTest {
    private val dayStart = java.time.Instant.parse("2026-03-10T07:00:00Z").toEpochMilli()

    // 01:00 en Panamá del 10 de marzo: todavía es el día de negocio del 9.
    private val draw = Draw(
        id = "noche",
        name = "Sorteo Noche",
        drawTime = "21:30",
        drawTimeSort = 1290,
        results = listOf("12", "34", "56"),
        resultsEnteredAt = dayStart - 3_600_000,
    )

    @Test
    fun archiveIsDatedByWhenTheResultsWereEntered() {
        assertEquals("2026-03-09", archivedResultsDate(draw))
        assertEquals("2026-03-09", archivedResultsData(draw)?.get("businessDate"))
        assertEquals("2026-03-09_noche", resultsArchiveId("2026-03-09", "noche"))
    }

    @Test
    fun nothingToArchiveWithoutResultsOrDate() {
        assertNull(archivedResultsData(draw.copy(results = null)))
        assertNull(archivedResultsData(draw.copy(results = emptyList())))
        assertNull(archivedResultsData(draw.copy(resultsEnteredAt = null)))
        assertNull(archivedResultsDate(draw.copy(resultsEnteredAt = null)))
    }

    @Test
    fun archivedDataRoundTrips() {
        val parsed = archivedResultsFromMap(archivedResultsData(draw)!!)

        assertEquals(
            ArchivedResults("2026-03-09", "noche", "Sorteo Noche", "21:30", 1290, listOf("12", "34", "56"), draw.resultsEnteredAt),
            parsed,
        )
    }

    @Test
    fun malformedArchivedDataIsIgnored() {
        assertNull(archivedResultsFromMap(mapOf("businessDate" to "2026-03-09", "drawId" to "noche")))
        assertNull(archivedResultsFromMap(mapOf("drawId" to "noche", "results" to listOf("12"))))
        assertNull(archivedResultsFromMap(mapOf("businessDate" to "2026-03-09", "results" to listOf("12"))))
    }
}
