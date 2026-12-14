package com.byrios.balotaspa.core

import java.math.BigDecimal
import java.time.LocalDate
import java.util.TreeMap

internal const val BACKING_FIELD = "chanceBackingV1"

/** In users/{uid} only. A present null value means unlimited, not "use the previous version". */
data class UserBacking(
    val baselineDay: Long,
    val baseline: Double?,
    val baselineByDraw: Map<String, Double?> = emptyMap(),
    val changes: Map<Long, Double?> = emptyMap(),
    val useArchivedDrawThreshold: Boolean = false,
) {
    private val byDay = TreeMap(changes)
    internal fun changeAt(day: Long): Map.Entry<Long, Double?>? = byDay.floorEntry(day)
}

private fun Double?.positivePieces(): Double? = this?.takeIf { it.isFinite() && it > 0 }

private fun legacyBacking(user: AppUser?, drawThreshold: Double?, settings: AppSettings): Double? {
    val personalLimit = user?.saleLimits?.perNumber
    return user?.excessThreshold.positivePieces()
        ?: personalLimit.positivePieces()
        ?: drawThreshold?.takeIf { it.isFinite() && it >= 0 }
        // An explicit legacy 0 opted out of the per-seller default; it did not cancel a draw's excess threshold.
        ?: if (personalLimit == 0.0) null else settings.saleLimits.perSeller.perNumber.positivePieces()
}

internal fun backingFor(user: AppUser?, draw: Draw, day: Long, settings: AppSettings): Double? {
    val policy = user?.backing
    if (policy == null || day < policy.baselineDay) return legacyBacking(user, draw.excessThreshold, settings)
    val change = policy.changeAt(day)
    if (change != null) return change.value
    if (draw.id in policy.baselineByDraw) return policy.baselineByDraw[draw.id]
    // A deleted draw may exist only in the archive, never in the collection read during migration.
    if (policy.useArchivedDrawThreshold) draw.excessThreshold?.takeIf { it.isFinite() && it >= 0 }?.let { return it }
    return policy.baseline
}

internal fun freezeLegacyBacking(user: AppUser, draws: List<Draw>, settings: AppSettings, yesterday: Long): UserBacking {
    user.backing?.let { return it }
    val baseline = legacyBacking(user, null, settings)
    return UserBacking(
        yesterday, baseline,
        draws.associate { it.id to legacyBacking(user, it.excessThreshold, settings) },
        useArchivedDrawThreshold = user.excessThreshold.positivePieces() == null && user.saleLimits?.perNumber.positivePieces() == null,
    )
}

internal fun UserBacking.toFirestore(): Map<String, Any?> = mapOf(
    "baselineDay" to baselineDay,
    "baseline" to baseline?.let(::firestoreNumber),
    "baselineByDraw" to baselineByDraw.mapValues { it.value?.let(::firestoreNumber) },
    "changes" to changes.mapKeys { it.key.toString() }.mapValues { it.value?.let(::firestoreNumber) },
    "useArchivedDrawThreshold" to useArchivedDrawThreshold,
)

internal fun backingFromMap(data: Map<String, Any?>?): UserBacking? {
    if (data == null) return null
    fun pieces(value: Any?): Double? = if (value == null) null else {
        requireNotNull((value as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= 0 })
    }
    return runCatching {
        val baselineDay = data["baselineDay"] as Number
        val day = baselineDay.toLong()
        require(day.toDouble() == baselineDay.toDouble() && data.containsKey("baseline"))
        LocalDate.ofEpochDay(day)
        val byDraw = requireNotNull(asMap(data["baselineByDraw"])).mapValues { pieces(it.value) }
        val changes = requireNotNull(asMap(data["changes"])).map { (key, value) ->
            val start = key.toLong()
            require(start >= day && start.toString() == key)
            LocalDate.ofEpochDay(start)
            start to pieces(value)
        }.toMap()
        UserBacking(day, pieces(data["baseline"]), byDraw, changes, data["useArchivedDrawThreshold"] == true)
    }.getOrNull()
}

internal data class BackingOccurrence(val drawId: String?, val day: Long)

internal fun backingYesterday(draws: List<Draw>, now: Long): Long {
    val legacy = draws.none(::isRegularDraw) || draws.any { isRegularDraw(it) && it.scheduleDays == null }
    return (if (legacy) LocalDate.parse(getBusinessDate(now)).toEpochDay() else panamaDay(now)) - 1
}

/** Use the same sale period/closing rules as Ventas, but never start an edit on yesterday. */
internal fun backingOccurrence(draws: List<Draw>, now: Long): BackingOccurrence {
    val today = panamaDay(now)
    val regular = draws.filter(::isRegularDraw)
    val active = regular.filter { it.isActive }
    val draw = active.singleOrNull() ?: regular.singleOrNull() ?: if (regular.isEmpty()) {
        return BackingOccurrence(null, today)
    } else throw StoreException("Deja un solo sorteo regular activo antes de cambiar los respaldos.")
    if (draw.saleTransferFromDay != null || draw.saleTransferToDay != null) {
        throw StoreException("Completa el traslado de fecha antes de cambiar los respaldos.")
    }
    val businessDate = getBusinessDate(now)
    val day = if (draw.scheduleDays == null) LocalDate.parse(businessDate).toEpochDay()
        else draw.currentDrawDay(today) ?: return BackingOccurrence(draw.id, today)
    val closed = !draw.isActive ||
        (!draw.results.isNullOrEmpty() && !draw.hasStaleResults(businessDate, today)) ||
        hasDrawClosedByTime(draw, getCurrentTimeMinutes(now), today)
    val start = if (closed) draw.scheduleDays?.firstOrNull { it > day } ?: (day + 1) else day
    return BackingOccurrence(draw.id, maxOf(today, start))
}

internal data class ObservedBacking(val policy: UserBacking?, val pieces: Double?)

internal fun observeBacking(user: AppUser, draw: Draw, day: Long, settings: AppSettings) =
    ObservedBacking(user.backing, backingFor(user, draw, day, settings))

internal class BackingEditPlan(
    private val draws: List<Draw>, private val settings: AppSettings,
    private val occurrence: BackingOccurrence, now: Long,
) {
    private val yesterday = backingYesterday(draws, now)
    private val draw = draws.firstOrNull { it.id == occurrence.drawId } ?: Draw("")

    init {
        if (backingOccurrence(draws, now) != occurrence) {
            throw StoreException("Cambió el sorteo o su fecha de cierre. Revisa la fecha y vuelve a confirmar.")
        }
    }

    fun revised(user: AppUser, expected: ObservedBacking, pieces: Double?): UserBacking {
        val latest = observeBacking(user, draw, occurrence.day, settings)
        // The automatic freeze can finish while the PIN dialog is open, without changing the displayed backing.
        val onlyMigrated = expected.policy == null && latest.policy?.changes?.isEmpty() == true && latest.pieces == expected.pieces
        if (latest != expected && !onlyMigrated) {
            throw StoreException("Cambió el respaldo de ${user.name}. Cierra el formulario para revisar los valores actualizados.")
        }
        val saved = freezeLegacyBacking(user, draws, settings, yesterday)
        if (occurrence.day < saved.baselineDay) throw StoreException("La fecha precede al historial de respaldo.")
        return saved.copy(changes = saved.changes + (occurrence.day to pieces))
    }
}

private val backingAmount = Regex("""(?:[0-9]+(?:\.[0-9]{1,2})?|\.[0-9]{1,2})""")

internal fun parseBackingPieces(input: String): Double {
    val text = input.trim().replace(',', '.')
    val value = text.toDoubleOrNull()
    if (value == null || !value.isFinite() || !backingAmount.matches(text) ||
        text.toBigDecimal().compareTo(BigDecimal.valueOf(value)) != 0
    ) {
        throw StoreException("Introduce una cantidad no negativa, con un máximo de dos decimales, o elige «Sin tope».")
    }
    return value
}
