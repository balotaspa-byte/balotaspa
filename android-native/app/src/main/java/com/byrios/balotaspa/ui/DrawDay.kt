package com.byrios.balotaspa.ui

import com.byrios.balotaspa.core.Ticket
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val drawDayFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)

internal fun formatDrawDay(day: Long): String = LocalDate.ofEpochDay(day).format(drawDayFormat)

internal fun Ticket.datedDrawName(name: String): String = drawDay?.let { "$name ${formatDrawDay(it)}" } ?: name
