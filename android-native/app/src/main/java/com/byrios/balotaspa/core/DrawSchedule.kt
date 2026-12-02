package com.byrios.balotaspa.core

import java.time.LocalDate

private const val DAY_MILLIS = 86_400_000L
private const val PANAMA_OFFSET = 18_000_000L

fun panamaDay(timestamp: Long = ServerTime.now()): Long = Math.floorDiv(timestamp - PANAMA_OFFSET, DAY_MILLIS)
fun panamaMidnight(day: Long): Long = day * DAY_MILLIS + PANAMA_OFFSET
fun Draw.currentDrawDay(today: Long = panamaDay()): Long? = scheduleDays?.firstOrNull { it >= today }
fun Draw.reportingDate(): String = currentDrawDay()?.let { LocalDate.ofEpochDay(it).toString() } ?: getBusinessDate()
fun Ticket.reportingDate(): String = drawDay?.let { LocalDate.ofEpochDay(it).toString() } ?: getBusinessDate(timestamp)

internal fun Draw.isPendingForResults(tickets: List<Ticket>, today: Long = panamaDay()): Boolean {
    if (!isActive || hasCompleteDrawResults(this)) return false
    if (scheduleDays != null) return currentDrawDay(today) != null
    return !isSpecial || tickets.any { id in it.drawIds || it.drawId == id }
}

internal fun Draw.canRecordResults(now: Long = ServerTime.now()): Boolean =
    scheduleDays == null || (currentDrawDay(panamaDay(now)) == panamaDay(now) &&
        hasDrawClosedByTime(this, getCurrentTimeMinutes(now), panamaDay(now)))

internal data class SalesWindow(val start: Long, val end: Long, val drawId: String? = null, val day: Long? = null) {
    fun include(ticket: Ticket): Ticket? {
        if (ticket.timestamp !in start until end) return null
        if (day == null) return ticket.takeIf { it.drawDay == null }
        if (drawId !in ticket.drawIds || (ticket.drawDay != null && ticket.drawDay != day)) return null
        return if (ticket.drawDay == null) ticket.copy(drawDay = day) else ticket
    }
}

internal fun Draw.windowFor(day: Long): SalesWindow {
    val days = requireNotNull(scheduleDays)
    val index = days.indexOf(day)
    require(index >= 0)
    val start = if (index == 0) requireNotNull(scheduleStart) else panamaMidnight(days[index - 1] + 1)
    return SalesWindow(start, panamaMidnight(day + 1), id, day)
}

internal fun salesWindow(draws: List<Draw>, now: Long = ServerTime.now()): SalesWindow? {
    val draw = draws.firstOrNull { isRegularDraw(it) && it.scheduleDays != null }
    if (draw != null) return draw.currentDrawDay(panamaDay(now))?.let(draw::windowFor)
    val start = getBusinessDayStart(now)
    return SalesWindow(start, start + DAY_MILLIS)
}

internal fun validateSchedule(days: List<Long>, previous: Draw?, today: Long) {
    if (days.size !in 1..5 || days != days.distinct().sorted() || days.first() < today) {
        throw StoreException("Selecciona de una a cinco fechas distintas, desde hoy en adelante.")
    }
    previous?.currentDrawDay(today)?.let {
        if (days.first() != it) throw StoreException("La fecha del sorteo en curso se conserva hasta que se archive.")
    }
}
