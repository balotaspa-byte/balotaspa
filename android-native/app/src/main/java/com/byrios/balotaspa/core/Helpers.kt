package com.byrios.balotaspa.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.random.Random

const val ADMIN_USERNAME = "admin01"
const val USER_EMAIL_DOMAIN = "@lottopro.system"
val PANAMA_ZONE: ZoneId = ZoneId.of("America/Panama")

private const val BUSINESS_DAY_START_MINUTES = 120
private const val BUSINESS_DAY_SHIFT_MS = 2L * 60 * 60 * 1000

// ---------------------------------------------------------------------------
// Login identity (loginEmailForUsername lives in com.byrios.balotaspa.LoginIdentity.kt)
// ---------------------------------------------------------------------------

fun normalizeUsername(username: String): String = username.trim().lowercase(Locale.ROOT)

/** Value shown in the login form for a stored username/email (admin e-mail -> "admin01"). */
fun rememberedUsername(value: String, adminEmail: String?): String {
    val normalized = normalizeUsername(value)
    if (!adminEmail.isNullOrEmpty() && normalized == normalizeUsername(adminEmail)) return ADMIN_USERNAME
    if (normalized.endsWith(USER_EMAIL_DOMAIN)) return normalized.dropLast(USER_EMAIL_DOMAIN.length)
    return normalized
}

// ---------------------------------------------------------------------------
// Time formatting
// ---------------------------------------------------------------------------

/** "23:00" -> "11:00 PM", "00:05" -> "12:05 AM". Empty input returns "". */
fun formatAMPM(time: String?): String {
    if (time.isNullOrEmpty()) return ""
    val parts = time.split(":")
    val minutes = parts.getOrNull(1) ?: "undefined"
    val hours = jsParseInt(parts[0])
    val ampm = if (hours != null && hours >= 12) "PM" else "AM"
    val h = hours?.rem(12)?.takeIf { it != 0L } ?: 12L
    return "$h:$minutes $ampm"
}

/** "HH:mm" -> minutes since midnight. Invalid parts count as 0. */
fun timeToMinutes(time: String?): Int {
    if (time.isNullOrEmpty()) return 0
    val parts = time.split(":").map { jsNumber(it) }
    val hours = parts.getOrNull(0)?.takeIf { it.isFinite() } ?: 0.0
    val minutes = parts.getOrNull(1)?.takeIf { it.isFinite() } ?: 0.0
    return (hours * 60 + minutes).toInt()
}

fun minutesToTime(minutes: Int): String {
    val h = Math.floorDiv(minutes, 60)
    val m = minutes % 60
    return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}"
}

// ---------------------------------------------------------------------------
// Ids
// ---------------------------------------------------------------------------

private const val BASE36 = "0123456789abcdefghijklmnopqrstuvwxyz"
private const val SELLER_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

fun generateId(): String = buildString { repeat(7) { append(BASE36[Random.nextInt(BASE36.length)]) } }

fun generateSellerId(): String = buildString { repeat(6) { append(SELLER_CHARS[Random.nextInt(SELLER_CHARS.length)]) } }

// ---------------------------------------------------------------------------
// Roles
// ---------------------------------------------------------------------------

fun normalizeUserRole(role: Any?): UserRole? {
    if (role !is String) return null
    return when (role.trim().lowercase(Locale.ROOT)) {
        "ceo" -> UserRole.CEO
        "vendedor", "seller" -> UserRole.VENDEDOR
        else -> null
    }
}

fun getUserRoleLabel(role: Any?): String {
    normalizeUserRole(role)?.let { return it.label }
    return if (role is String && role.isNotBlank()) role else "Rol no reconocido"
}

// ---------------------------------------------------------------------------
// Plays
// ---------------------------------------------------------------------------

private val NON_DIGITS = Regex("\\D")

/** "3412" -> "12-34" (sorted pair). Anything that is not 4 digits is returned unchanged. */
fun normalizePale(number: String): String {
    val digits = number.replace(NON_DIGITS, "")
    if (digits.length != 4) return number
    return listOf(digits.substring(0, 2), digits.substring(2, 4)).sorted().joinToString("-")
}

fun getPaleParts(number: String?): Pair<String, String>? {
    val digits = (number ?: "").replace(NON_DIGITS, "")
    if (digits.length != 4) return null
    val sorted = listOf(digits.substring(0, 2), digits.substring(2, 4)).sorted()
    return sorted[0] to sorted[1]
}

/** "3412" -> "34-12" (keeps the entered order). */
fun formatPaleAsEntered(number: String): String {
    val digits = number.replace(NON_DIGITS, "")
    if (digits.length != 4) return number
    return "${digits.substring(0, 2)}-${digits.substring(2, 4)}"
}

private fun isPaleTypeName(type: String?): Boolean {
    val normalized = Normalizer.normalize(type ?: "", Normalizer.Form.NFC).uppercase(Locale.ROOT)
    return normalized == "PALÉ" || normalized == "PALÃ‰" || normalized == "PALE"
}

fun formatPlayNumberForDisplay(number: String?, type: String?): String {
    if (number.isNullOrEmpty()) return ""
    return if (isPaleTypeName(type)) formatPaleAsEntered(number) else number
}

fun formatPlayNumberForDisplay(number: String?, type: GameType): String = formatPlayNumberForDisplay(number, type.wire)

/** PL / BE / BL / CH */
fun getPlayTypeAbbreviation(type: String): String = when {
    isPaleTypeName(type) -> "PL"
    type.uppercase(Locale.ROOT) == "BILLETE_ESPECIAL" -> "BE"
    type.uppercase(Locale.ROOT) == "BILLETE" -> "BL"
    else -> "CH"
}

fun getPlayTypeAbbreviation(type: GameType): String = getPlayTypeAbbreviation(type.wire)

private val NON_WORD = Regex("[^A-Za-z0-9_]")

fun getCustomerDisplayName(customerName: String?, sequenceNumber: Int?, fallbackSeed: String? = null): String {
    val cleanName = (customerName ?: "").trim()
    if (cleanName.isNotEmpty()) return cleanName.uppercase(Locale.ROOT)
    if (sequenceNumber != null) return "CLIENTE GENERAL ${sequenceNumber.toString().padStart(4, '0')}"
    val fallback = (fallbackSeed ?: "").replace(NON_WORD, "").takeLast(4).uppercase(Locale.ROOT)
    return if (fallback.isNotEmpty()) "CLIENTE GENERAL $fallback" else "CLIENTE GENERAL"
}

// ---------------------------------------------------------------------------
// Business day (starts at 02:00 America/Panama)
// ---------------------------------------------------------------------------

/** Minutes since midnight in America/Panama for [now] (server-corrected epoch ms). */
fun getCurrentTimeMinutes(now: Long = ServerTime.now()): Int {
    val time = Instant.ofEpochMilli(now).atZone(PANAMA_ZONE)
    return time.hour * 60 + time.minute
}

/** "yyyy-MM-dd" business date: timestamps before 02:00 Panama belong to the previous day. */
fun getBusinessDateForTimestamp(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp - BUSINESS_DAY_SHIFT_MS).atZone(PANAMA_ZONE).toLocalDate().toString()

fun getBusinessDate(timestamp: Long = ServerTime.now()): String = getBusinessDateForTimestamp(timestamp)

/** Epoch ms of 07:00 UTC (02:00 Panama) of the business date of [timestamp]. */
fun getBusinessDayStart(timestamp: Long = ServerTime.now()): Long =
    getBusinessDayStart(LocalDate.parse(getBusinessDate(timestamp)))

internal fun getBusinessDayStart(date: LocalDate): Long = date.atTime(7, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

fun toBusinessMinutes(minutes: Int): Int = (minutes - BUSINESS_DAY_START_MINUTES + 1440) % 1440

// ---------------------------------------------------------------------------
// Draw ordering / status
// ---------------------------------------------------------------------------

private fun drawMinutes(draw: Draw): Double {
    draw.drawTimeSort?.let { return it.toDouble() }
    if (draw.drawTime.isEmpty()) return Double.POSITIVE_INFINITY
    val parts = draw.drawTime.split(":").map { jsNumber(it) }
    val hours = parts.getOrNull(0) ?: Double.NaN
    val minutes = parts.getOrNull(1) ?: Double.NaN
    return if (hours.isFinite() && minutes.isFinite()) hours * 60 + minutes else Double.POSITIVE_INFINITY
}

/** Upcoming draws first (distance from now, wrapping at midnight); draws without time last. */
fun sortDrawsByTime(draws: List<Draw>, nowMinutes: Int = getCurrentTimeMinutes()): List<Draw> {
    fun distance(minutes: Double): Double {
        val delta = minutes - nowMinutes
        return if (delta < 0) delta + 24 * 60 else delta
    }
    return draws.sortedWith { a, b ->
        val aMinutes = drawMinutes(a)
        val bMinutes = drawMinutes(b)
        when {
            !aMinutes.isFinite() -> if (bMinutes.isFinite()) 1 else 0
            !bMinutes.isFinite() -> -1
            else -> {
                val byDistance = distance(aMinutes).compareTo(distance(bMinutes))
                if (byDistance != 0) byDistance else aMinutes.compareTo(bMinutes)
            }
        }
    }
}

fun sortDrawsChronologically(draws: List<Draw>): List<Draw> = draws.sortedBy { drawMinutes(it) }

fun sortDrawsByScheduleDescending(draws: List<Draw>): List<Draw> = sortDrawsChronologically(draws).reversed()

fun toCents(amount: Double): Long = Math.round(amount * 100)

fun fromCents(cents: Long): Double = cents / 100.0

/** en-US with exactly 2 decimals: 1234.5 -> "1,234.50". */
fun formatCurrency(amount: Double): String = String.format(Locale.US, "%,.2f", amount)

private fun Draw.hasResultsEntered(): Boolean = !results.isNullOrEmpty()

fun getDrawStatus(draw: Draw, nowMinutes: Int = getCurrentTimeMinutes()): DrawStatus {
    if (draw.hasResultsEntered()) return DrawStatus.CLOSED
    return if (hasDrawClosedByTime(draw, nowMinutes)) DrawStatus.CLOSED else DrawStatus.OPEN
}

fun hasDrawClosedByTime(closeTimeSort: Int?, nowMinutes: Int = getCurrentTimeMinutes()): Boolean {
    if (closeTimeSort == null) return false
    return toBusinessMinutes(nowMinutes) >= toBusinessMinutes(closeTimeSort)
}

fun hasDrawClosedByTime(draw: Draw, nowMinutes: Int = getCurrentTimeMinutes(), today: Long = panamaDay()): Boolean {
    if (draw.scheduleDays == null) return hasDrawClosedByTime(draw.closeTimeSort, nowMinutes)
    val day = draw.currentDrawDay(today) ?: return true
    return day == today && nowMinutes >= (draw.closeTimeSort ?: 0)
}

private fun minutesUntilClose(draw: Draw, nowMinutes: Int): Double {
    val close = draw.closeTimeSort ?: return Double.POSITIVE_INFINITY
    return (toBusinessMinutes(close) - toBusinessMinutes(nowMinutes)).toDouble()
}

/** Open draw (no results, not closed by time) closest to its closing time. */
fun getNearestOpenDrawId(draws: List<Draw>, nowMinutes: Int = getCurrentTimeMinutes()): String? =
    draws.filter { !it.hasResultsEntered() && !hasDrawClosedByTime(it, nowMinutes) }
        .sortedBy { minutesUntilClose(it, nowMinutes) }
        .firstOrNull()?.id

/**
 * Order: nearest open draw, up to 3 recently closed draws without results (filled with the most
 * recent results), the remaining open draws, older closed draws and older results.
 */
fun sortDrawsByActivity(
    draws: List<Draw>,
    nowMinutes: Int = getCurrentTimeMinutes(),
    nearestOpenId: String? = getNearestOpenDrawId(draws, nowMinutes),
): List<Draw> {
    val withResults = draws.filter { it.hasResultsEntered() }
        .sortedWith(compareByDescending<Draw> { it.resultsEnteredAt ?: 0L }.thenByDescending { it.drawTimeSort ?: 0 })
    val pending = draws.filter { !it.hasResultsEntered() }
    val closed = pending.filter { hasDrawClosedByTime(it, nowMinutes) }
        .sortedByDescending { toBusinessMinutes(it.closeTimeSort ?: 0) }
    val open = pending.filter { !hasDrawClosedByTime(it, nowMinutes) }
        .sortedBy { minutesUntilClose(it, nowMinutes) }

    val top = open.firstOrNull { it.id == nearestOpenId }
    val recentClosed = closed.take(3)
    val recentResults = withResults.take(3 - recentClosed.size)
    val farOpen = open.filter { it !== top }
    return buildList {
        if (top != null) add(top)
        addAll(recentClosed)
        addAll(recentResults)
        addAll(farOpen)
        addAll(closed.drop(3))
        addAll(withResults.drop(recentResults.size))
    }
}

// ---------------------------------------------------------------------------
// JavaScript number/string semantics used by the web code
// ---------------------------------------------------------------------------

/** Number(x.toFixed(2)): rounds the exact binary value half away from zero. */
fun toFixed2(value: Double): Double =
    if (!value.isFinite()) value else BigDecimal(value).setScale(2, RoundingMode.HALF_UP).toDouble()

/** Number.prototype.toFixed. */
fun jsToFixed(value: Double, digits: Int): String = when {
    value.isNaN() -> "NaN"
    value.isInfinite() -> if (value > 0) "Infinity" else "-Infinity"
    else -> BigDecimal(value).setScale(digits, RoundingMode.HALF_UP).toPlainString()
}

/** String(number) for the values used by the app (integers without ".0"). */
fun jsNumberToString(value: Double): String = when {
    value.isNaN() -> "NaN"
    value.isInfinite() -> if (value > 0) "Infinity" else "-Infinity"
    value == Math.rint(value) && kotlin.math.abs(value) < 1e21 -> BigDecimal(value).toPlainString()
    else -> BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
}

private val JS_DECIMAL = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?$")

/** Number(string): blank -> 0, invalid -> NaN. */
fun jsNumber(value: String?): Double {
    val trimmed = (value ?: "").trim()
    if (trimmed.isEmpty()) return 0.0
    return when {
        trimmed == "Infinity" || trimmed == "+Infinity" -> Double.POSITIVE_INFINITY
        trimmed == "-Infinity" -> Double.NEGATIVE_INFINITY
        trimmed.startsWith("0x", ignoreCase = true) -> trimmed.substring(2).toLongOrNull(16)?.toDouble() ?: Double.NaN
        JS_DECIMAL.matches(trimmed) -> trimmed.toDoubleOrNull() ?: Double.NaN
        else -> Double.NaN
    }
}

/** parseInt(value, 10); null means NaN. */
fun jsParseInt(value: String?): Long? {
    val trimmed = (value ?: "").trimStart()
    var index = 0
    var negative = false
    if (index < trimmed.length && (trimmed[index] == '+' || trimmed[index] == '-')) {
        negative = trimmed[index] == '-'
        index++
    }
    val start = index
    while (index < trimmed.length && trimmed[index] in '0'..'9') index++
    if (index == start) return null
    val parsed = trimmed.substring(start, index).toLongOrNull() ?: return null
    return if (negative) -parsed else parsed
}

/** String.prototype.slice. */
fun jsSlice(value: String, start: Int, end: Int = value.length): String {
    val length = value.length
    val from = if (start < 0) maxOf(length + start, 0) else minOf(start, length)
    val to = if (end < 0) maxOf(length + end, 0) else minOf(end, length)
    return if (from >= to) "" else value.substring(from, to)
}

/** String.prototype.substring. */
fun jsSubstring(value: String, start: Int, end: Int = value.length): String {
    val a = start.coerceIn(0, value.length)
    val b = end.coerceIn(0, value.length)
    return value.substring(minOf(a, b), maxOf(a, b))
}
