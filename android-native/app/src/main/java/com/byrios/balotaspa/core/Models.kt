package com.byrios.balotaspa.core

import com.google.firebase.Timestamp
import java.text.Normalizer
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Error with a user-facing Spanish message. */
class StoreException(message: String, cause: Throwable? = null) : Exception(message, cause)

enum class GameType(val wire: String) {
    CHANCE("CHANCE"),
    PALE("PALÉ"),
    BILLETE("BILLETE"),
    BILLETE_ESPECIAL("BILLETE_ESPECIAL");

    companion object {
        fun fromWireOrNull(value: String?): GameType? {
            if (value == null) return null
            return when (Normalizer.normalize(value.trim(), Normalizer.Form.NFC).uppercase(Locale.ROOT)) {
                "CHANCE" -> CHANCE
                "PALÉ", "PALE", "PALÃ‰" -> PALE
                "BILLETE" -> BILLETE
                "BILLETE_ESPECIAL" -> BILLETE_ESPECIAL
                else -> null
            }
        }

        fun fromWire(value: String?): GameType = fromWireOrNull(value) ?: CHANCE
    }
}

enum class UserRole(val wire: String, val label: String) {
    CEO("CEO", "Admin"),
    VENDEDOR("VENDEDOR", "Vendedor"),
}

enum class Page { SALES, HISTORY, STATS, SETTINGS, RESULTS, WINNERS, SETTLEMENT, ARCHIVES, DASHBOARD }

enum class DrawStatus { OPEN, CLOSED }

data class AllowedSpecialBets(
    val chance: Boolean? = null,
    val pale: Boolean = false,
    val billete: Boolean = false,
    val billeteExtra: Boolean? = null,
)

data class SpecialPrizeRule(
    val resultDigits: Int = 0,
    val chanceEnabled: Boolean = false,
    /** "first" | "last" */
    val chanceSegment: String? = null,
    val chancePayoutPerPiece: Double? = null,
    val billeteEnabled: Boolean = false,
    val billeteSegment: String? = null,
    val billeteExtraEnabled: Boolean = false,
    val billeteExtraSegment: String? = null,
    /** Index = number of matched digits. */
    val billeteExtraPayouts: List<Double> = emptyList(),
)

data class SpecialPalePairRule(
    val firstPrizeIndex: Int,
    val secondPrizeIndex: Int,
    val enabled: Boolean,
    val multiplier: Double,
)

data class Draw(
    val id: String,
    /** "normal" | "special" | null (legacy = normal) */
    val drawType: String? = null,
    val name: String = "",
    val drawTime: String = "",
    val drawTimeSort: Int? = null,
    val closeTime: String = "",
    val closeTimeSort: Int? = null,
    /** Cuts per report -> (number -> pieces): "local" = pieces sold, "globalExcess" = excess pieces (legacy "global" is ignored). */
    val excessBaseline: Map<String, Map<String, Double>>? = null,
    val excessThreshold: Double? = null,
    val digitsMode: Int = 2,
    val prizeCount: Int? = null,
    val chancePricePerPiece: Double? = null,
    val specialChancePayouts: List<Double?>? = null,
    /** "first" | "last" */
    val chanceMatchPosition: String? = null,
    val billeteMatchPosition: String? = null,
    /** Indexed by prize position; a null element means "no rule" for that position, like the web. */
    val specialPrizeRules: List<SpecialPrizeRule?>? = null,
    val specialPalePairs: List<SpecialPalePairRule>? = null,
    val specialBilleteDigits: Int? = null,
    val allowedSpecialBets: AllowedSpecialBets = AllowedSpecialBets(),
    val isActive: Boolean = true,
    val results: List<String>? = null,
    val resultsEnteredAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val createdBy: String = "",
    val updatedBy: String = "",
    val scheduleDays: List<Long>? = null,
    val scheduleStart: Long? = null,
    val resultDay: Long? = null,
    val saleTransferFromDay: Long? = null,
    val saleTransferToDay: Long? = null,
    val saleTransferStartAt: Long? = null,
    val saleTransferEndAt: Long? = null,
) {
    val isSpecial: Boolean get() = drawType == "special"
}

data class Entry(
    val number: String,
    val amount: Double,
    val pieces: Double,
    val type: GameType,
    val prize: Double? = null,
    /** "pending" | "winner" | "loser" */
    val status: String? = null,
    /** "1er", "2do", "1er + 2do", ... */
    val winningPosition: String? = null,
    val priceId: String? = null,
    val id: String? = null,
)

data class DrawEntryGroup(
    val drawId: String,
    val drawName: String,
    val entries: List<Entry>,
    val subtotal: Double,
)

data class Ticket(
    val id: String,
    val userId: String? = null,
    val drawId: String? = null,
    val drawIds: List<String> = emptyList(),
    val drawNames: List<String> = emptyList(),
    val entryTypes: List<GameType>? = null,
    val hasResults: Boolean? = null,
    val isWinner: Boolean? = null,
    val drawEntries: List<DrawEntryGroup>? = null,
    val entries: List<Entry> = emptyList(),
    val total: Double = 0.0,
    /** Epoch milliseconds. */
    val timestamp: Long = 0L,
    val isPaid: Boolean? = null,
    val totalPrize: Double? = null,
    val customerName: String = "",
    val sequenceNumber: Int? = null,
    val sellerName: String = "",
    val sellerId: String? = null,
    val commission: Double = 0.0,
    val commissionRateApplied: Double? = null,
    val drawDay: Long? = null,
)

data class ChancePayouts(val first: Double = 60.0, val second: Double = 8.0, val third: Double = 4.0)

data class ChancePrice(
    val id: String,
    val name: String,
    val value: Double,
    val isDefault: Boolean? = null,
    val payouts: ChancePayouts = ChancePayouts(),
)

data class PalePayouts(val firstSecond: Double = 1000.0, val firstThird: Double = 1000.0, val secondThird: Double = 200.0)

data class PaleSettings(
    val enabled: Boolean = true,
    val minAmount: Double = 0.10,
    val maxAmountPerPlay: Double = 5.0,
    val globalLimitPerCombination: Double = 5.0,
    val payouts: PalePayouts = PalePayouts(),
)

data class BilletePayouts(
    val exact4: Double = 0.0,
    val exact3PrefixOrSuffix: Double = 0.0,
    val exact2PrefixOrSuffix: Double = 0.0,
    val lastDigit: Double? = null,
)

data class BilletePayoutTable(
    val firstPrize: BilletePayouts = BilletePayouts(2000.0, 50.0, 3.0, 0.0),
    val secondPrize: BilletePayouts = BilletePayouts(600.0, 20.0, 2.0),
    val thirdPrize: BilletePayouts = BilletePayouts(300.0, 10.0, 1.0),
)

data class BilleteSettings(
    val enabled: Boolean = true,
    val unitPrice: Double = 1.0,
    val globalLimitPerNumber: Double = 5.0,
    val payouts: BilletePayoutTable = BilletePayoutTable(),
)

data class AppSettings(
    val pricePerTime: Double = 1.0,
    val chancePrices: List<ChancePrice> = listOf(ChancePrice("default", "Normal", 1.0, true, ChancePayouts())),
    val commissionRate: Double = 0.2,
    val pale: PaleSettings = PaleSettings(),
    val billete: BilleteSettings = BilleteSettings(),
    val saleLimits: SaleLimitSettings = SaleLimitSettings(),
)

data class AppUser(
    val id: String,
    val name: String,
    val username: String,
    val email: String? = null,
    val role: UserRole,
    /** "active" | "inactive" */
    val status: String = "active",
    val commission: Double = 0.2,
    val sellerId: String? = null,
    val pin: String? = null,
    /** Epoch milliseconds. */
    val createdAt: Long? = null,
    /** Legacy profile fields: retained for coverage migration and pre-migration dates, not sale validation. */
    val saleLimits: UserSaleLimits? = null,
    val excessThreshold: Double? = null,
    /** Backend-only fields; never include these in client writes. Epoch seconds, like Firebase auth_time. */
    val passwordChangeRequired: Boolean = false,
    val passwordValidAfter: Long = 0,
    val backing: UserBacking? = null,
)

fun Draw.toPublicFirestore(): Map<String, Any?> =
    copy(
        excessBaseline = null,
        excessThreshold = null,
        saleTransferFromDay = null,
        saleTransferToDay = null,
        saleTransferStartAt = null,
        saleTransferEndAt = null,
    ).toFirestore()

// Historical fallback only; regular draw edits must not change this field.
internal const val REPORT_THRESHOLD_FIELD = "reportExcessThreshold"

// ---------------------------------------------------------------------------
// Parsing helpers (tolerant: never throw, wrong types become null)
// ---------------------------------------------------------------------------

internal fun asDouble(value: Any?): Double? = when (value) {
    is Number -> value.toDouble().takeIf { it.isFinite() }
    is String -> value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    else -> null
}

internal fun asInt(value: Any?): Int? = asDouble(value)?.toInt()

internal fun asLong(value: Any?): Long? = when (value) {
    is Long -> value
    is Int -> value.toLong()
    else -> asDouble(value)?.toLong()
}

internal fun asString(value: Any?): String? = value as? String

internal fun asBool(value: Any?): Boolean? = value as? Boolean

@Suppress("UNCHECKED_CAST")
internal fun asMap(value: Any?): Map<String, Any?>? = value as? Map<String, Any?>

internal fun asList(value: Any?): List<*>? = value as? List<*>

/** Converts numbers, Firestore [Timestamp] and [Date] values to epoch milliseconds. */
fun millisOf(value: Any?): Long? = when (value) {
    is Number -> asLong(value)
    is Timestamp -> value.seconds * 1000L + value.nanoseconds / 1_000_000
    is Date -> value.time
    else -> null
}

/** Integral doubles are written as integers, like the JS SDK does for safe integers. */
fun firestoreNumber(value: Double): Any =
    if (value.isFinite() && value == Math.rint(value) && abs(value) <= 9_007_199_254_740_991.0 &&
        !(value == 0.0 && 1.0 / value < 0)
    ) value.toLong() else value

private fun MutableMap<String, Any?>.putIfNotNull(key: String, value: Any?) {
    if (value != null) put(key, value)
}

// ---------------------------------------------------------------------------
// Draw
// ---------------------------------------------------------------------------

fun AllowedSpecialBets.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    putIfNotNull("chance", chance)
    put("pale", pale)
    put("billete", billete)
    putIfNotNull("billeteExtra", billeteExtra)
}

fun allowedSpecialBetsFromMap(data: Map<String, Any?>?): AllowedSpecialBets = AllowedSpecialBets(
    chance = asBool(data?.get("chance")),
    pale = asBool(data?.get("pale")) ?: false,
    billete = asBool(data?.get("billete")) ?: false,
    billeteExtra = asBool(data?.get("billeteExtra")),
)

fun SpecialPrizeRule.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    put("resultDigits", resultDigits.toLong())
    put("chanceEnabled", chanceEnabled)
    putIfNotNull("chanceSegment", chanceSegment)
    putIfNotNull("chancePayoutPerPiece", chancePayoutPerPiece?.let(::firestoreNumber))
    put("billeteEnabled", billeteEnabled)
    putIfNotNull("billeteSegment", billeteSegment)
    put("billeteExtraEnabled", billeteExtraEnabled)
    putIfNotNull("billeteExtraSegment", billeteExtraSegment)
    put("billeteExtraPayouts", billeteExtraPayouts.map(::firestoreNumber))
}

fun specialPrizeRuleFromMap(data: Map<String, Any?>): SpecialPrizeRule = SpecialPrizeRule(
    resultDigits = asInt(data["resultDigits"]) ?: 0,
    chanceEnabled = asBool(data["chanceEnabled"]) ?: false,
    chanceSegment = asString(data["chanceSegment"]),
    chancePayoutPerPiece = asDouble(data["chancePayoutPerPiece"]),
    billeteEnabled = asBool(data["billeteEnabled"]) ?: false,
    billeteSegment = asString(data["billeteSegment"]),
    billeteExtraEnabled = asBool(data["billeteExtraEnabled"]) ?: false,
    billeteExtraSegment = asString(data["billeteExtraSegment"]),
    billeteExtraPayouts = asList(data["billeteExtraPayouts"])?.map { asDouble(it) ?: 0.0 } ?: emptyList(),
)

fun SpecialPalePairRule.toFirestore(): Map<String, Any?> = mapOf(
    "firstPrizeIndex" to firstPrizeIndex.toLong(),
    "secondPrizeIndex" to secondPrizeIndex.toLong(),
    "enabled" to enabled,
    "multiplier" to firestoreNumber(multiplier),
)

fun specialPalePairFromMap(data: Map<String, Any?>): SpecialPalePairRule? {
    val first = asInt(data["firstPrizeIndex"]) ?: return null
    val second = asInt(data["secondPrizeIndex"]) ?: return null
    return SpecialPalePairRule(first, second, asBool(data["enabled"]) ?: false, asDouble(data["multiplier"]) ?: 0.0)
}

fun Draw.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    put("id", id)
    putIfNotNull("scheduleDays", scheduleDays)
    putIfNotNull("scheduleStart", scheduleStart)
    putIfNotNull("resultDay", resultDay)
    putIfNotNull("saleTransferFromDay", saleTransferFromDay)
    putIfNotNull("saleTransferToDay", saleTransferToDay)
    putIfNotNull("saleTransferStartAt", saleTransferStartAt)
    putIfNotNull("saleTransferEndAt", saleTransferEndAt)
    putIfNotNull("drawType", drawType)
    put("name", name)
    put("drawTime", drawTime)
    putIfNotNull("drawTimeSort", drawTimeSort?.toLong())
    put("closeTime", closeTime)
    putIfNotNull("closeTimeSort", closeTimeSort?.toLong())
    putIfNotNull(
        "excessBaseline",
        excessBaseline?.mapValues { (_, counts) -> counts.mapValues { (_, pieces) -> firestoreNumber(pieces) } },
    )
    putIfNotNull("excessThreshold", excessThreshold?.let(::firestoreNumber))
    put("digitsMode", digitsMode.toLong())
    putIfNotNull("prizeCount", prizeCount?.toLong())
    putIfNotNull("chancePricePerPiece", chancePricePerPiece?.let(::firestoreNumber))
    putIfNotNull("specialChancePayouts", specialChancePayouts?.map { payout -> payout?.let(::firestoreNumber) })
    putIfNotNull("chanceMatchPosition", chanceMatchPosition)
    putIfNotNull("billeteMatchPosition", billeteMatchPosition)
    putIfNotNull("specialPrizeRules", specialPrizeRules?.map { rule -> rule?.toFirestore() })
    putIfNotNull("specialPalePairs", specialPalePairs?.map { pair -> pair.toFirestore() })
    putIfNotNull("specialBilleteDigits", specialBilleteDigits?.toLong())
    put("allowedSpecialBets", allowedSpecialBets.toFirestore())
    put("isActive", isActive)
    putIfNotNull("results", results)
    putIfNotNull("resultsEnteredAt", resultsEnteredAt)
    put("createdAt", createdAt)
    put("updatedAt", updatedAt)
    put("createdBy", createdBy)
    put("updatedBy", updatedBy)
}

fun drawFromMap(id: String, data: Map<String, Any?>): Draw? = runCatching {
    Draw(
        id = id,
        scheduleDays = asList(data["scheduleDays"])?.map { (it as Number).toLong() },
        scheduleStart = millisOf(data["scheduleStart"]),
        resultDay = (data["resultDay"] as? Number)?.toLong(),
        saleTransferFromDay = (data["saleTransferFromDay"] as? Number)?.toLong(),
        saleTransferToDay = (data["saleTransferToDay"] as? Number)?.toLong(),
        saleTransferStartAt = millisOf(data["saleTransferStartAt"]),
        saleTransferEndAt = millisOf(data["saleTransferEndAt"]),
        drawType = asString(data["drawType"]),
        name = asString(data["name"]) ?: "",
        drawTime = asString(data["drawTime"]) ?: "",
        drawTimeSort = asInt(data["drawTimeSort"]),
        closeTime = asString(data["closeTime"]) ?: "",
        closeTimeSort = asInt(data["closeTimeSort"]),
        excessBaseline = asMap(data["excessBaseline"])?.mapNotNull { (scope, counts) ->
            asMap(counts)?.let { map -> scope to map.mapNotNull { (number, pieces) -> asDouble(pieces)?.let { number to it } }.toMap() }
        }?.toMap(),
        excessThreshold = asDouble(data.getOrDefault(REPORT_THRESHOLD_FIELD, data["excessThreshold"])),
        digitsMode = asInt(data["digitsMode"]) ?: 2,
        prizeCount = asInt(data["prizeCount"]),
        chancePricePerPiece = asDouble(data["chancePricePerPiece"]),
        specialChancePayouts = asList(data["specialChancePayouts"])?.map { asDouble(it) },
        chanceMatchPosition = asString(data["chanceMatchPosition"]),
        billeteMatchPosition = asString(data["billeteMatchPosition"]),
        specialPrizeRules = asList(data["specialPrizeRules"])?.map { rule -> asMap(rule)?.let(::specialPrizeRuleFromMap) },
        specialPalePairs = asList(data["specialPalePairs"])?.mapNotNull { pair -> asMap(pair)?.let(::specialPalePairFromMap) },
        specialBilleteDigits = asInt(data["specialBilleteDigits"]),
        allowedSpecialBets = allowedSpecialBetsFromMap(asMap(data["allowedSpecialBets"])),
        isActive = asBool(data["isActive"]) ?: true,
        results = asList(data["results"])?.map { it as? String ?: "" },
        resultsEnteredAt = millisOf(data["resultsEnteredAt"]),
        createdAt = millisOf(data["createdAt"]) ?: 0L,
        updatedAt = millisOf(data["updatedAt"]) ?: 0L,
        createdBy = asString(data["createdBy"]) ?: "",
        updatedBy = asString(data["updatedBy"]) ?: "",
    )
}.getOrNull()

// ---------------------------------------------------------------------------
// Entry / DrawEntryGroup / Ticket
// ---------------------------------------------------------------------------

fun Entry.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    putIfNotNull("id", id)
    put("number", number)
    put("amount", firestoreNumber(amount))
    put("pieces", firestoreNumber(pieces))
    put("type", type.wire)
    putIfNotNull("prize", prize?.let(::firestoreNumber))
    putIfNotNull("status", status)
    putIfNotNull("winningPosition", winningPosition)
    putIfNotNull("priceId", priceId)
}

/** Returns null for entries without a string number or with an unknown type. */
fun entryFromMap(data: Map<String, Any?>): Entry? = runCatching<Entry?> {
    val number = asString(data["number"]) ?: return@runCatching null
    val type = GameType.fromWireOrNull(asString(data["type"])) ?: return@runCatching null
    Entry(
        number = number,
        amount = asDouble(data["amount"]) ?: 0.0,
        pieces = asDouble(data["pieces"]) ?: 0.0,
        type = type,
        prize = asDouble(data["prize"]),
        status = asString(data["status"]),
        winningPosition = asString(data["winningPosition"]),
        priceId = asString(data["priceId"]),
        id = asString(data["id"]),
    )
}.getOrNull()

private fun entriesFrom(value: Any?): List<Entry> =
    asList(value)?.mapNotNull { item -> asMap(item)?.let(::entryFromMap) } ?: emptyList()

fun DrawEntryGroup.toFirestore(): Map<String, Any?> = mapOf(
    "drawId" to drawId,
    "drawName" to drawName,
    "entries" to entries.map { it.toFirestore() },
    "subtotal" to firestoreNumber(subtotal),
)

/** Returns null when drawId is missing; a missing subtotal is computed from the entries. */
fun drawEntryGroupFromMap(data: Map<String, Any?>): DrawEntryGroup? = runCatching<DrawEntryGroup?> {
    val drawId = asString(data["drawId"])?.takeIf { it.isNotBlank() } ?: return@runCatching null
    val entries = entriesFrom(data["entries"])
    DrawEntryGroup(
        drawId = drawId,
        drawName = asString(data["drawName"]) ?: "",
        entries = entries,
        subtotal = asDouble(data["subtotal"]) ?: toFixed2(entries.sumOf { it.amount }),
    )
}.getOrNull()

fun Ticket.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    put("id", id)
    putIfNotNull("drawDay", drawDay)
    putIfNotNull("userId", userId)
    putIfNotNull("drawId", drawId)
    put("drawIds", drawIds)
    put("drawNames", drawNames)
    putIfNotNull("entryTypes", entryTypes?.map { it.wire })
    putIfNotNull("hasResults", hasResults)
    putIfNotNull("isWinner", isWinner)
    putIfNotNull("drawEntries", drawEntries?.map { it.toFirestore() })
    put("entries", this@toFirestore.entries.map { it.toFirestore() })
    put("total", firestoreNumber(total))
    put("timestamp", timestamp)
    putIfNotNull("isPaid", isPaid)
    putIfNotNull("totalPrize", totalPrize?.let(::firestoreNumber))
    put("customerName", customerName)
    putIfNotNull("sequenceNumber", sequenceNumber?.toLong())
    put("sellerName", sellerName)
    putIfNotNull("sellerId", sellerId)
    put("commission", firestoreNumber(commission))
    putIfNotNull("commissionRateApplied", commissionRateApplied?.let(::firestoreNumber))
}

/** Returns null when the document cannot be used (missing timestamp), like the web filters. */
fun ticketFromMap(id: String, data: Map<String, Any?>): Ticket? = runCatching<Ticket?> {
    val timestamp = millisOf(data["timestamp"]) ?: return@runCatching null
    Ticket(
        id = id,
        drawDay = (data["drawDay"] as? Number)?.toLong(),
        userId = asString(data["userId"]),
        drawId = asString(data["drawId"]),
        drawIds = asList(data["drawIds"])?.map { it as? String ?: "" } ?: emptyList(),
        drawNames = asList(data["drawNames"])?.map { it as? String ?: "" } ?: emptyList(),
        entryTypes = asList(data["entryTypes"])?.mapNotNull { GameType.fromWireOrNull(it as? String) },
        hasResults = asBool(data["hasResults"]),
        isWinner = asBool(data["isWinner"]),
        drawEntries = asList(data["drawEntries"])?.mapNotNull { group -> asMap(group)?.let(::drawEntryGroupFromMap) },
        entries = entriesFrom(data["entries"]),
        total = asDouble(data["total"]) ?: 0.0,
        timestamp = timestamp,
        isPaid = asBool(data["isPaid"]),
        totalPrize = asDouble(data["totalPrize"]),
        customerName = asString(data["customerName"]) ?: "",
        sequenceNumber = asInt(data["sequenceNumber"]),
        sellerName = asString(data["sellerName"]) ?: "",
        sellerId = asString(data["sellerId"]),
        commission = asDouble(data["commission"]) ?: 0.0,
        commissionRateApplied = asDouble(data["commissionRateApplied"]),
    )
}.getOrNull()

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

fun ChancePrice.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    put("id", id)
    put("name", name)
    put("value", firestoreNumber(value))
    putIfNotNull("isDefault", isDefault)
    put(
        "payouts",
        mapOf(
            "first" to firestoreNumber(payouts.first),
            "second" to firestoreNumber(payouts.second),
            "third" to firestoreNumber(payouts.third),
        ),
    )
}

fun chancePriceFromMap(data: Map<String, Any?>): ChancePrice? {
    val id = asString(data["id"]) ?: return null
    val payouts = asMap(data["payouts"])
    val defaults = ChancePayouts()
    return ChancePrice(
        id = id,
        name = asString(data["name"]) ?: "",
        value = asDouble(data["value"]) ?: 0.0,
        isDefault = asBool(data["isDefault"]),
        payouts = if (payouts == null) defaults else ChancePayouts(
            first = asDouble(payouts["first"]) ?: defaults.first,
            second = asDouble(payouts["second"]) ?: defaults.second,
            third = asDouble(payouts["third"]) ?: defaults.third,
        ),
    )
}

/** Fields written to gameSettings/general (pale and billete live in their own documents). */
fun AppSettings.toFirestoreGeneral(): Map<String, Any?> = mapOf(
    "pricePerTime" to firestoreNumber(pricePerTime),
    "chancePrices" to chancePrices.map { it.toFirestore() },
    "commissionRate" to firestoreNumber(commissionRate),
)

/** Shallow merge of gameSettings/general like the web (`sessionResetAt` is ignored). */
fun AppSettings.mergeGeneral(data: Map<String, Any?>): AppSettings = copy(
    pricePerTime = asDouble(data["pricePerTime"]) ?: pricePerTime,
    chancePrices = asList(data["chancePrices"])?.mapNotNull { price -> asMap(price)?.let(::chancePriceFromMap) } ?: chancePrices,
    commissionRate = asDouble(data["commissionRate"]) ?: commissionRate,
    saleLimits = asMap(data["saleLimits"])?.let(::saleLimitSettingsFromMap) ?: saleLimits,
)

fun SaleLimits.toFirestore(): Map<String, Any?> = mapOf(
    "perNumber" to firestoreNumber(perNumber),
    "total" to firestoreNumber(total),
)

private fun positiveLimit(value: Any?): Double = asDouble(value)?.takeIf { it > 0 } ?: 0.0

fun saleLimitsFromMap(data: Map<String, Any?>?): SaleLimits =
    SaleLimits(perNumber = positiveLimit(data?.get("perNumber")), total = positiveLimit(data?.get("total")))

/** gameSettings/general.saleLimits = { perSeller: {perNumber, total}, shared: {perNumber, total} }. */
fun SaleLimitSettings.toFirestore(): Map<String, Any?> = mapOf(
    "perSeller" to perSeller.toFirestore(),
    "shared" to shared.toFirestore(),
)

fun saleLimitSettingsFromMap(data: Map<String, Any?>): SaleLimitSettings = SaleLimitSettings(
    perSeller = saleLimitsFromMap(asMap(data["perSeller"])),
    shared = saleLimitsFromMap(asMap(data["shared"])),
)

/** users/{uid}.saleLimits: un campo ausente usa el global; 0 = sin límite. */
fun UserSaleLimits.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    putIfNotNull("perNumber", perNumber?.let(::firestoreNumber))
    putIfNotNull("total", total?.let(::firestoreNumber))
}

fun userSaleLimitsFromMap(data: Map<String, Any?>?): UserSaleLimits? {
    if (data == null) return null
    return UserSaleLimits(
        perNumber = asDouble(data["perNumber"])?.takeIf { it >= 0 },
        total = asDouble(data["total"])?.takeIf { it >= 0 },
    ).takeUnless { it.isEmpty }
}

fun PaleSettings.toFirestore(): Map<String, Any?> = mapOf(
    "enabled" to enabled,
    "minAmount" to firestoreNumber(minAmount),
    "maxAmountPerPlay" to firestoreNumber(maxAmountPerPlay),
    "globalLimitPerCombination" to firestoreNumber(globalLimitPerCombination),
    "payouts" to mapOf(
        "firstSecond" to firestoreNumber(payouts.firstSecond),
        "firstThird" to firestoreNumber(payouts.firstThird),
        "secondThird" to firestoreNumber(payouts.secondThird),
    ),
)

fun PaleSettings.merge(data: Map<String, Any?>): PaleSettings {
    val payoutData = asMap(data["payouts"])
    return copy(
        enabled = asBool(data["enabled"]) ?: enabled,
        minAmount = asDouble(data["minAmount"]) ?: minAmount,
        maxAmountPerPlay = asDouble(data["maxAmountPerPlay"]) ?: maxAmountPerPlay,
        globalLimitPerCombination = asDouble(data["globalLimitPerCombination"]) ?: globalLimitPerCombination,
        payouts = if (payoutData == null) payouts else PalePayouts(
            firstSecond = asDouble(payoutData["firstSecond"]) ?: payouts.firstSecond,
            firstThird = asDouble(payoutData["firstThird"]) ?: payouts.firstThird,
            secondThird = asDouble(payoutData["secondThird"]) ?: payouts.secondThird,
        ),
    )
}

fun BilletePayouts.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    put("exact4", firestoreNumber(exact4))
    put("exact3PrefixOrSuffix", firestoreNumber(exact3PrefixOrSuffix))
    put("exact2PrefixOrSuffix", firestoreNumber(exact2PrefixOrSuffix))
    putIfNotNull("lastDigit", lastDigit?.let(::firestoreNumber))
}

private fun BilletePayouts.merge(data: Map<String, Any?>?): BilletePayouts = if (data == null) this else BilletePayouts(
    exact4 = asDouble(data["exact4"]) ?: exact4,
    exact3PrefixOrSuffix = asDouble(data["exact3PrefixOrSuffix"]) ?: exact3PrefixOrSuffix,
    exact2PrefixOrSuffix = asDouble(data["exact2PrefixOrSuffix"]) ?: exact2PrefixOrSuffix,
    lastDigit = if (data.containsKey("lastDigit")) asDouble(data["lastDigit"]) else lastDigit,
)

fun BilleteSettings.toFirestore(): Map<String, Any?> = mapOf(
    "enabled" to enabled,
    "unitPrice" to firestoreNumber(unitPrice),
    "globalLimitPerNumber" to firestoreNumber(globalLimitPerNumber),
    "payouts" to mapOf(
        "firstPrize" to payouts.firstPrize.toFirestore(),
        "secondPrize" to payouts.secondPrize.toFirestore(),
        "thirdPrize" to payouts.thirdPrize.toFirestore(),
    ),
)

fun BilleteSettings.merge(data: Map<String, Any?>): BilleteSettings {
    val payoutData = asMap(data["payouts"])
    return copy(
        enabled = asBool(data["enabled"]) ?: enabled,
        unitPrice = asDouble(data["unitPrice"]) ?: unitPrice,
        globalLimitPerNumber = asDouble(data["globalLimitPerNumber"]) ?: globalLimitPerNumber,
        payouts = if (payoutData == null) payouts else BilletePayoutTable(
            firstPrize = payouts.firstPrize.merge(asMap(payoutData["firstPrize"])),
            secondPrize = payouts.secondPrize.merge(asMap(payoutData["secondPrize"])),
            thirdPrize = payouts.thirdPrize.merge(asMap(payoutData["thirdPrize"])),
        ),
    )
}

// ---------------------------------------------------------------------------
// Users
// ---------------------------------------------------------------------------

fun AppUser.toFirestore(): Map<String, Any?> = buildMap<String, Any?> {
    put("id", id)
    put("name", name)
    put("username", username)
    putIfNotNull("email", email)
    put("role", role.wire)
    put("status", status)
    put("commission", firestoreNumber(commission))
    putIfNotNull("sellerId", sellerId)
    putIfNotNull("pin", pin)
    putIfNotNull("createdAt", createdAt?.let { Timestamp(Date(it)) })
    putIfNotNull("saleLimits", saleLimits?.takeUnless { it.isEmpty }?.toFirestore())
    putIfNotNull("excessThreshold", excessThreshold?.let(::firestoreNumber))
    putIfNotNull(BACKING_FIELD, backing?.toFirestore())
}

/** Returns null when the role is not supported (the web skips those profiles). */
fun appUserFromMap(id: String, data: Map<String, Any?>): AppUser? = runCatching<AppUser?> {
    val role = normalizeUserRole(data["role"]) ?: return@runCatching null
    AppUser(
        id = id,
        name = asString(data["name"]) ?: "",
        username = asString(data["username"]) ?: "",
        email = asString(data["email"]),
        role = role,
        status = asString(data["status"]) ?: "active",
        commission = asDouble(data["commission"]) ?: 0.2,
        sellerId = asString(data["sellerId"]),
        pin = asString(data["pin"]),
        createdAt = millisOf(data["createdAt"]),
        saleLimits = userSaleLimitsFromMap(asMap(data["saleLimits"])),
        excessThreshold = asDouble(data["excessThreshold"])?.takeIf { it > 0 },
        passwordChangeRequired = data["passwordChangeRequired"] == true,
        passwordValidAfter = (data["passwordValidAfter"] as? Number)?.toLong() ?: 0L,
        backing = backingFromMap(asMap(data[BACKING_FIELD])),
    )
}.getOrNull()

/**
 * Converts model objects, enums and numbers inside partial-update maps to Firestore values.
 * Unknown values (FieldValue, Timestamp, Blob...) are passed through untouched.
 */
fun firestoreValue(value: Any?): Any? = when (value) {
    null -> null
    is Double -> firestoreNumber(value)
    is Float -> firestoreNumber(value.toDouble())
    is Int -> value.toLong()
    is GameType -> value.wire
    is UserRole -> value.wire
    is Draw -> value.toFirestore()
    is Ticket -> value.toFirestore()
    is Entry -> value.toFirestore()
    is DrawEntryGroup -> value.toFirestore()
    is AppUser -> value.toFirestore()
    is AllowedSpecialBets -> value.toFirestore()
    is SpecialPrizeRule -> value.toFirestore()
    is SpecialPalePairRule -> value.toFirestore()
    is ChancePrice -> value.toFirestore()
    is PaleSettings -> value.toFirestore()
    is BilleteSettings -> value.toFirestore()
    is BilletePayouts -> value.toFirestore()
    is UserSaleLimits -> value.toFirestore()
    is SaleLimitSettings -> value.toFirestore()
    is List<*> -> value.map(::firestoreValue)
    is Map<*, *> -> value.entries.associate { (key, item) -> key.toString() to firestoreValue(item) }
    else -> value
}
