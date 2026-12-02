package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Port of src/utils/scannedTicket.test.ts. */
class ScannedTicketTest {
    private val entry = mapOf<String, Any?>("number" to "12", "type" to "CHANCE", "amount" to 1L, "pieces" to 1L, "prize" to 60L)
    private val timestamp = Instant.parse("2026-03-05T12:00:00Z").toEpochMilli()
    private val ticket = mapOf<String, Any?>(
        "userId" to "owner",
        "timestamp" to timestamp,
        "total" to 1L,
        "drawIds" to listOf("draw"),
        "drawNames" to listOf("Sorteo"),
        "entries" to listOf(entry),
    )
    private val live = DocumentData("abc123", ticket)
    private val archivedData = mapOf<String, Any?>(
        "ticketId" to "abc123",
        "userId" to "owner",
        "businessDate" to "2026-03-05",
        "ticketSnapshot" to ticket,
        "drawEntries" to listOf(mapOf("drawId" to "draw", "drawName" to "Sorteo", "entries" to listOf(entry), "subtotal" to 1L)),
        "drawSnapshots" to listOf(mapOf("id" to "draw", "digitsMode" to 2L, "results" to listOf("12", "34", "56"))),
    )
    private val archived = DocumentData("2026-03-05_abc123", archivedData)

    private fun assertRejected(fragment: String, block: () -> Unit) {
        val error = assertThrows(StoreException::class.java) { block() }
        assertTrue(error.message, error.message!!.contains(fragment))
    }

    @Test
    fun extractsTicketIdsFromQrValues() {
        assertEquals("abc123", getTicketIdFromQr("abc123"))
        assertEquals("abc123", getTicketIdFromQr("https://example.test/ticket/abc123"))
        assertNull(getTicketIdFromQr("https://example.test/ticket/a%2Fb"))
        assertNull(getTicketIdFromQr(".."))
    }

    @Test
    fun liveTicketsUseStoredPrizesOnlyAfterTheirBusinessDay() {
        assertEquals(false, resolveScannedTicket("abc123", live, emptyList(), "2026-03-05").useStoredPrizes)
        assertEquals(true, resolveScannedTicket("abc123", live, emptyList(), "2026-03-06").useStoredPrizes)
    }

    @Test
    fun advanceQrUsesTheDrawDateInsteadOfTheSaleDate() {
        val drawDay = java.time.LocalDate.parse("2026-03-10").toEpochDay()
        val advance = live.copy(data = ticket + ("drawDay" to drawDay))
        assertEquals(false, resolveScannedTicket("abc123", advance, emptyList(), "2026-03-07", drawDay - 3).useStoredPrizes)
        assertEquals(false, resolveScannedTicket("abc123", advance, emptyList(), "2026-03-10", drawDay).useStoredPrizes)
        assertEquals(true, resolveScannedTicket("abc123", advance, emptyList(), "2026-03-10", drawDay + 1).useStoredPrizes)
    }

    @Test
    fun archivedTicketsKeepTheirPrizesAndDrawSnapshots() {
        val historical = resolveScannedTicket("abc123", null, listOf(archived), "2026-03-06")
        assertEquals(true, historical.useStoredPrizes)
        assertEquals(60.0, historical.ticket.entries[0].prize!!, 1e-9)
        assertEquals(listOf("12", "34", "56"), historical.drawSnapshots!![0].results)
        assertEquals(listOf("draw"), historical.ticket.drawIds)
    }

    @Test
    fun rejectsMissingAmbiguousFutureAndIncompleteTickets() {
        assertRejected("No se encontró") { resolveScannedTicket("abc123", null, emptyList(), "2026-03-06") }
        assertRejected("varios tickets") { resolveScannedTicket("abc123", live, listOf(archived), "2026-03-06") }
        assertRejected("varios tickets") { resolveScannedTicket("abc123", null, listOf(archived, archived), "2026-03-06") }
        assertRejected("fecha futura") { resolveScannedTicket("abc123", live, emptyList(), "2026-03-04") }
        assertRejected("incompleto") {
            resolveScannedTicket("abc123", null, listOf(archived.copy(data = archivedData + ("drawSnapshots" to emptyList<Any>()))), "2026-03-06")
        }
        assertRejected("incompleto") {
            resolveScannedTicket("abc123", null, listOf(archived.copy(data = archivedData + ("userId" to "other"))), "2026-03-06")
        }
    }
}
