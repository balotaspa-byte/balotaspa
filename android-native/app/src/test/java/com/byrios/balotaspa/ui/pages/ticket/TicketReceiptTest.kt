package com.byrios.balotaspa.ui.pages.ticket

import com.byrios.balotaspa.core.DocumentData
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.resolveScannedTicket
import com.byrios.balotaspa.core.toFirestore
import com.byrios.balotaspa.ui.datedDrawName
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TicketReceiptTest {
    private val ticket = Ticket(
        id = "abc123", userId = "seller", drawIds = listOf("draw"), drawNames = listOf("La Primera"),
        entries = listOf(Entry(number = "12", amount = 1.0, pieces = 1.0, type = GameType.CHANCE)),
        total = 1.0, timestamp = LocalDate.parse("2027-01-02").atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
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
        val receipt = formatTicketThermalReceipt(reprint, listOf(laterDraw))
        assertTrue(receipt.lineSequence().any { it.trim() == expected })
        assertTrue(receipt.lineSequence().any { it.trim() == "Fecha de venta: 2/1/2027" })
    }

    @Test
    fun sameDaySalePrintsOneDrawDateEvenWhenTheNameAlreadyContainsIt() {
        val date = LocalDate.parse("2027-01-06")
        val saleTime = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val expected = "06/01/2027"
        for (name in listOf("La Primera", "La Primera $expected", "La Primera 6/1/2027", "La Primera 2 PM - 2027-01-06")) {
            val sold = ticket.copy(drawDay = date.toEpochDay(), timestamp = saleTime, drawNames = listOf(name))
            val receipt = formatTicketThermalReceipt(sold, listOf(laterDraw))
            assertEquals(1, Regex("""\d{1,2}/\d{1,2}/\d{4}|\d{4}-\d{2}-\d{2}""").findAll(receipt).count())
            assertTrue(receipt.contains(expected))
            assertTrue(receipt.contains("Hora de venta:"))
            assertEquals(sold.datedDrawName(name), sold.datedDrawName(sold.datedDrawName(name)))
        }
    }

    @Test
    fun legacyReceiptDoesNotInventAScheduledDate() {
        assertEquals("La Primera", ticket.datedDrawName("La Primera"))
        val receipt = formatTicketThermalReceipt(ticket, listOf(laterDraw))
        assertTrue(receipt.contains("Fecha de venta:"))
        assertTrue(receipt.lineSequence().any { it.trim() == "La Primera" })
    }
}
