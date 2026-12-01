package com.byrios.balotaspa.core

import kotlin.math.abs

/** One play sent to the bet-limit validation (only PALÉ / BILLETE / BILLETE_ESPECIAL). */
data class BetLimitRequest(val drawId: String, val type: GameType, val number: String, val amount: Double)

data class BetLimitValidation(val success: Boolean, val message: String? = null)

/** Fixed limit per combination and draw used by the `validateTicketBetLimits` Cloud Function. */
const val SERVER_BET_LIMIT = 5.0
const val BET_LIMIT_BATCH = 450

val BET_LIMIT_TYPES: Set<GameType> = setOf(GameType.PALE, GameType.BILLETE, GameType.BILLETE_ESPECIAL)

fun betKey(drawId: String, type: GameType, number: String): String = "$drawId|${type.wire}|$number"

fun normalizeBetNumber(type: GameType, number: String): String = if (type == GameType.PALE) normalizePale(number) else number

/** Port of SalesPanel.validateDraftBetLimits request building (amounts per draw/type/number). */
fun buildBetLimitRequests(entryMap: Map<String, List<Entry>>, drawIds: List<String>): List<BetLimitRequest> {
    val amounts = LinkedHashMap<String, BetLimitRequest>()
    drawIds.forEach { drawId ->
        (entryMap[drawId] ?: emptyList()).forEach { entry ->
            if (entry.type !in BET_LIMIT_TYPES) return@forEach
            val number = normalizeBetNumber(entry.type, entry.number)
            val key = betKey(drawId, entry.type, number)
            val existing = amounts[key]
            amounts[key] = BetLimitRequest(drawId, entry.type, number, toFixed2((existing?.amount ?: 0.0) + entry.amount))
        }
    }
    return amounts.values.toList()
}

/** Port of the function's `parseRequestedBets`; throws [StoreException] with the server messages. */
fun parseRequestedBets(bets: List<BetLimitRequest>): Map<String, Double> {
    if (bets.size > BET_LIMIT_BATCH) throw StoreException("La solicitud de jugadas no es válida.")
    val totals = LinkedHashMap<String, Double>()
    bets.forEach { bet ->
        val number = normalizeBetNumber(bet.type, bet.number)
        if (bet.drawId.isEmpty() || bet.type !in BET_LIMIT_TYPES || number.isEmpty() || !bet.amount.isFinite() || bet.amount <= 0) {
            throw StoreException("Una jugada no tiene datos válidos.")
        }
        val key = betKey(bet.drawId, bet.type, number)
        totals[key] = toFixed2((totals[key] ?: 0.0) + bet.amount)
    }
    return totals
}

/** Limited plays of one ticket summed per draw/type/number (port of `ticketBets`). */
fun ticketBetTotals(ticket: Ticket): Map<String, Double> {
    val groups = ticket.drawEntries?.takeIf { it.isNotEmpty() }
        ?: ticket.drawIds.map { DrawEntryGroup(it, "", ticket.entries, 0.0) }
    val totals = LinkedHashMap<String, Double>()
    groups.forEach { group ->
        group.entries.forEach { entry ->
            if (entry.type !in BET_LIMIT_TYPES) return@forEach
            val number = normalizeBetNumber(entry.type, entry.number)
            if (number.isEmpty() || !entry.amount.isFinite() || entry.amount <= 0) return@forEach
            val key = betKey(group.drawId, entry.type, number)
            totals[key] = toFixed2((totals[key] ?: 0.0) + entry.amount)
        }
    }
    return totals
}

/** Sums the limited plays of tickets sold on [businessDate] at or after [cutoff] (port of `totalsFromTickets`). */
fun totalsFromTickets(tickets: Collection<Ticket>, businessDate: String, cutoff: Long): Map<String, Double> {
    val totals = HashMap<String, Double>()
    tickets.forEach { ticket ->
        if (ticket.timestamp < cutoff || getBusinessDateForTimestamp(ticket.timestamp) != businessDate) return@forEach
        ticketBetTotals(ticket).forEach { (key, amount) ->
            totals[key] = toFixed2((totals[key] ?: 0.0) + amount)
        }
    }
    return totals
}

/**
 * Compares proposed amounts with the amounts already sold (same rule and message as the Cloud Function).
 * [limitFor] defaults to the server's fixed limit.
 */
fun evaluateBetLimits(
    proposed: Map<String, Double>,
    totals: Map<String, Double>,
    limitFor: (GameType) -> Double = { SERVER_BET_LIMIT },
): BetLimitValidation {
    for ((key, requested) in proposed) {
        val parts = key.split("|")
        val type = GameType.fromWire(parts.getOrNull(1))
        val number = parts.getOrNull(2) ?: ""
        val current = totals[key] ?: 0.0
        val limit = limitFor(type)
        if (current >= limit - 0.00001 || current + requested > limit + 0.00001) {
            val label = if (type == GameType.PALE) "Palé" else "Billete"
            return BetLimitValidation(
                false,
                "La combinación $label $number alcanzó el límite permitido de \$${jsToFixed(limit, 2)} en este sorteo.",
            )
        }
    }
    return BetLimitValidation(true)
}

/** Limit configured in settings (not enforced by the web server, which always uses [SERVER_BET_LIMIT]). */
fun betLimitFor(type: GameType, settings: AppSettings): Double {
    val configured = if (type == GameType.PALE) settings.pale.globalLimitPerCombination else settings.billete.globalLimitPerNumber
    return if (configured.isFinite() && configured > 0) configured else SERVER_BET_LIMIT
}

// ---------------------------------------------------------------------------
// Límites de venta de chance: piezas por sorteo y día comercial.
// ---------------------------------------------------------------------------

private const val PIECES_EPSILON = 0.000001

const val SALE_COUNTERS_COLLECTION = "saleCounters"

/** Piezas por sorteo y día comercial; 0 = sin límite. */
data class SaleLimits(val perNumber: Double = 0.0, val total: Double = 0.0) {
    val isActive: Boolean get() = perNumber > 0 || total > 0
}

/** [perSeller]: cupo por defecto de cada usuario (Admin incluido); [shared]: suma de las ventas de todos. */
data class SaleLimitSettings(val perSeller: SaleLimits = SaleLimits(), val shared: SaleLimits = SaleLimits())

/** Límite individual de un usuario: null usa el global, 0 = sin límite. */
data class UserSaleLimits(val perNumber: Double? = null, val total: Double? = null) {
    val isEmpty: Boolean get() = perNumber == null && total == null
}

fun sellerSaleLimits(settings: SaleLimitSettings, user: UserSaleLimits?): SaleLimits = SaleLimits(
    perNumber = user?.perNumber ?: settings.perSeller.perNumber,
    total = user?.total ?: settings.perSeller.total,
)

/** Piezas de chance por número. */
data class SaleUsage(val byNumber: Map<String, Double> = emptyMap()) {
    val total: Double get() = byNumber.values.sum()

    operator fun get(number: String): Double = byNumber[number] ?: 0.0

    operator fun plus(other: SaleUsage): SaleUsage = combine(other, 1.0)

    operator fun minus(other: SaleUsage): SaleUsage = combine(other, -1.0)

    fun clampedAtZero(): SaleUsage = SaleUsage(byNumber.filterValues { it > PIECES_EPSILON })

    /** True si algún número o el total sube respecto a [previous] (solo entonces se validan límites). */
    fun increasesOver(previous: SaleUsage): Boolean =
        total > previous.total + PIECES_EPSILON || byNumber.any { (number, pieces) -> pieces > previous[number] + PIECES_EPSILON }

    private fun combine(other: SaleUsage, sign: Double): SaleUsage {
        val merged = LinkedHashMap(byNumber)
        other.byNumber.forEach { (number, pieces) -> merged[number] = (merged[number] ?: 0.0) + sign * pieces }
        return SaleUsage(merged.filterValues { abs(it) > PIECES_EPSILON })
    }
}

fun saleUsageOf(entries: List<Entry>): SaleUsage {
    val totals = LinkedHashMap<String, Double>()
    entries.forEach { entry ->
        if (entry.type != GameType.CHANCE || !entry.pieces.isFinite() || entry.pieces <= 0) return@forEach
        totals[entry.number] = (totals[entry.number] ?: 0.0) + entry.pieces
    }
    return SaleUsage(totals)
}

fun ticketSaleUsage(ticket: Ticket, drawId: String): SaleUsage = saleUsageOf(getEntriesForDraw(ticket, drawId))

/** Piezas vendidas en [drawId] el [businessDate]; [userId] null suma a todos los usuarios. */
fun saleUsageFromTickets(
    tickets: Collection<Ticket>,
    drawId: String,
    businessDate: String,
    userId: String? = null,
    excludedTicketId: String? = null,
): SaleUsage = tickets
    .filter { ticket ->
        ticket.id != excludedTicketId && (userId == null || ticket.userId == userId) &&
            getBusinessDateForTimestamp(ticket.timestamp) == businessDate
    }
    .fold(SaleUsage()) { usage, ticket -> usage + ticketSaleUsage(ticket, drawId) }

fun saleCounterId(drawId: String, businessDate: String): String = "${drawId}_$businessDate"

/** Lee `saleCounters/{drawId}_{businessDate}` = { drawId, businessDate, numbers: { "25": piezas } }. */
fun saleUsageFromCounter(data: Map<String, Any?>?): SaleUsage = SaleUsage(
    asMap(data?.get("numbers")).orEmpty().mapNotNull { (number, pieces) -> asDouble(pieces)?.let { number to it } }.toMap(),
).clampedAtZero()

/** Cambio de piezas de un contador `saleCounters/{drawId}_{businessDate}`. */
data class SaleCounterDelta(val drawId: String, val businessDate: String, val usage: SaleUsage) {
    val counterId: String get() = saleCounterId(drawId, businessDate)
}

/** Cambios por contador al pasar de [previous] a [next] (null = ticket inexistente o eliminado). */
fun saleCounterDeltas(previous: Ticket?, next: Ticket?): List<SaleCounterDelta> {
    val totals = LinkedHashMap<Pair<String, String>, SaleUsage>()
    fun apply(ticket: Ticket?, add: Boolean) {
        if (ticket == null) return
        val businessDate = getBusinessDateForTimestamp(ticket.timestamp)
        normalizeTicketDrawEntries(ticket).map { it.drawId }.distinct().forEach { drawId ->
            val key = drawId to businessDate
            val current = totals[key] ?: SaleUsage()
            val usage = ticketSaleUsage(ticket, drawId)
            totals[key] = if (add) current + usage else current - usage
        }
    }
    apply(next, add = true)
    apply(previous, add = false)
    return totals.filterValues { it.byNumber.isNotEmpty() }
        .map { (key, usage) -> SaleCounterDelta(key.first, key.second, usage) }
}

fun piecesText(value: Double): String {
    val text = jsNumberToString(Math.round(value * 1_000_000) / 1_000_000.0)
    return if (text == "1") "1 pieza" else "$text piezas"
}

/**
 * Valida las piezas de un ticket ([proposed]) contra lo ya vendido sin contar ese ticket ([sellerUsed] del dueño,
 * [sharedUsed] de todos). [previous] son las piezas que el ticket ya tenía: bajar o mantener nunca se bloquea.
 */
fun evaluateSaleLimits(
    proposed: SaleUsage,
    previous: SaleUsage,
    sellerUsed: SaleUsage,
    sellerLimits: SaleLimits,
    sharedUsed: SaleUsage,
    sharedLimits: SaleLimits,
): BetLimitValidation {
    for (number in proposed.byNumber.keys.sorted()) {
        val requested = proposed[number]
        if (requested <= previous[number] + PIECES_EPSILON) continue
        val message = numberLimitMessage(number, requested, sellerUsed[number], sellerLimits.perNumber, "por vendedor")
            ?: numberLimitMessage(number, requested, sharedUsed[number], sharedLimits.perNumber, "general")
        if (message != null) return BetLimitValidation(false, message)
    }
    if (proposed.total > previous.total + PIECES_EPSILON) {
        val message = totalLimitMessage(proposed.total, sellerUsed.total, sellerLimits.total, "por vendedor")
            ?: totalLimitMessage(proposed.total, sharedUsed.total, sharedLimits.total, "general")
        if (message != null) return BetLimitValidation(false, message)
    }
    return BetLimitValidation(true)
}

/** Piezas que aún admite [number] (usos ya incluyen el borrador; null = sin límite aplicable). */
fun availableSalePieces(
    number: String,
    sellerUsed: SaleUsage,
    sellerLimits: SaleLimits,
    sharedUsed: SaleUsage,
    sharedLimits: SaleLimits,
): Double? = listOfNotNull(
    sellerLimits.perNumber.takeIf { it > 0 }?.minus(sellerUsed[number]),
    sharedLimits.perNumber.takeIf { it > 0 }?.minus(sharedUsed[number]),
    sellerLimits.total.takeIf { it > 0 }?.minus(sellerUsed.total),
    sharedLimits.total.takeIf { it > 0 }?.minus(sharedUsed.total),
).minOrNull()?.coerceAtLeast(0.0)

private fun remainingPiecesText(available: Double): String {
    val text = piecesText(available)
    return if (text == "1 pieza") "queda 1 pieza disponible" else "quedan $text disponibles"
}

private fun numberLimitMessage(number: String, requested: Double, used: Double, limit: Double, scope: String): String? {
    if (limit <= 0 || used + requested <= limit + PIECES_EPSILON) return null
    val available = limit - used
    return if (available <= PIECES_EPSILON) {
        "El número $number está bloqueado: alcanzó el límite $scope de ${piecesText(limit)} en este sorteo."
    } else {
        "Al número $number solo le ${remainingPiecesText(available)} (límite $scope: ${piecesText(limit)})."
    }
}

private fun totalLimitMessage(requested: Double, used: Double, limit: Double, scope: String): String? {
    if (limit <= 0 || used + requested <= limit + PIECES_EPSILON) return null
    val available = limit - used
    return if (available <= PIECES_EPSILON) {
        "Ventas bloqueadas: se alcanzó el límite $scope de ${piecesText(limit)} en este sorteo."
    } else {
        "Solo ${remainingPiecesText(available)} en este sorteo (límite $scope: ${piecesText(limit)})."
    }
}
