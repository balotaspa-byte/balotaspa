package com.byrios.balotaspa.ui

import com.byrios.balotaspa.core.Ticket
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val drawDayFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
private val saleDayFormat = DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT)

internal fun formatDrawDay(day: Long): String = LocalDate.ofEpochDay(day).format(drawDayFormat)

internal fun Ticket.datedDrawName(name: String): String {
    val day = drawDay ?: return name
    val date = LocalDate.ofEpochDay(day)
    val dateInName = Regex("""(?<!\d)(?:0?${date.dayOfMonth}[/-]0?${date.monthValue}[/-]${date.year}|$date)(?!\d)""")
    val printedDate = formatDrawDay(day)
    return dateInName.find(name)?.let { name.replaceRange(it.range, printedDate) } ?: "$name $printedDate"
}

internal fun Ticket.receiptSaleDate(): String? {
    val sale = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
    return sale.takeUnless { it.toEpochDay() == drawDay }?.format(saleDayFormat)
}
