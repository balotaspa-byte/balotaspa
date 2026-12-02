package com.byrios.balotaspa.ui.pages.ticket

import com.byrios.balotaspa.core.DocumentData
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.resolveScannedTicket
import com.byrios.balotaspa.core.toFirestore
import com.byrios.balotaspa.ui.datedDrawName
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TicketReceiptTest {
    private val ticket = Ticket(
        id = "abc123", userId = "seller", drawIds = listOf("draw"), drawNames = listOf("La Primera"),
        entries = listOf(Entry(number = "12", amount = 1.0, pieces = 1.0, type = GameType.CHANCE)),
        total = 1.0, timestamp = Instant.parse("2027-01-02T18:00:00Z").toEpochMilli(),
    )
    private val laterDraw = Draw(id = "draw", scheduleDays = listOf(LocalDate.parse("2027-02-04").toEpochDay()))

    @Test
    fun scannedReceiptUsesTheSoldDrawDateNotTheSaleOrNextDrawDate() {
        val sold = ticket.copy(drawDay = LocalDate.parse("2027-01-06").toEpochDay())
        val scanDay = LocalDate.parse("2027-01-07")
        val reprint = resolveScannedTicket(
            sold.id, DocumentData(sold.id, sold.toFirestore()), emptyList(), scanDay.toString(), scanDay.toEpochDay(),
        ).ticket
        val expected = "La Primera 06/01/2027"
        assertEquals(expected, reprint.datedDrawName(reprint.drawNames.single()))
        assertTrue(formatTicketThermalReceipt(reprint, listOf(laterDraw)).lineSequence().any { it.trim() == expected })
    }

    @Test
    fun legacyReceiptDoesNotInventAScheduledDate() {
        assertEquals("La Primera", ticket.datedDrawName("La Primera"))
        assertTrue(formatTicketThermalReceipt(ticket, listOf(laterDraw)).lineSequence().any { it.trim() == "La Primera" })
    }
}
