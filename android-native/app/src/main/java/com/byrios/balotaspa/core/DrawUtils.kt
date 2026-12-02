package com.byrios.balotaspa.core

fun isRegularDraw(draw: Draw): Boolean = draw.drawType != "special"

fun isRegularDraw(drawType: String?): Boolean = drawType != "special"

fun areRegularDrawIds(drawIds: List<String>, draws: List<Draw>): Boolean =
    drawIds.all { id -> draws.any { it.id == id && isRegularDraw(it) } }

private val PRIZE_POSITION_LABELS = listOf("1ro", "2do", "3ro", "4to", "5to", "6to", "7mo", "8vo", "9no", "10mo")
private val WINNING_POSITIONS = listOf("1er", "2do", "3er", "4to", "5to", "6to", "7mo", "8vo", "9no", "10mo")

/** True when only excessBaseline / excessThreshold differ. */
fun isExcessOnlyDrawChange(previous: Draw?, next: Draw): Boolean {
    if (previous == null) return false
    return previous.copy(excessBaseline = null, excessThreshold = null) ==
        next.copy(excessBaseline = null, excessThreshold = null)
}

fun getDrawPrizeCount(draw: Draw): Int =
    if (draw.isSpecial) ((draw.prizeCount?.takeIf { it != 0 }) ?: 3).coerceIn(1, 10) else 3

fun getDrawPrizeDigits(draw: Draw, index: Int): Int =
    if (draw.isSpecial) {
        draw.specialPrizeRules?.getOrNull(index)?.resultDigits?.takeIf { it != 0 } ?: draw.digitsMode
    } else {
        draw.digitsMode
    }

fun hasCompleteDrawResults(draw: Draw): Boolean {
    val results = draw.results ?: return false
    return results.size == getDrawPrizeCount(draw) &&
        results.withIndex().all { (index, result) -> result.length == getDrawPrizeDigits(draw, index) }
}

/**
 * Resultados ingresados en un día de negocio anterior al de [businessDate]. Ya no valen para hoy: la web los borraba
 * a las 02:00 (Panamá) con una función programada y aquí los oculta la app y el Admin los archiva.
 * Sin `resultsEnteredAt` no se pueden fechar, así que se conservan.
 */
fun Draw.hasStaleResults(businessDate: String = getBusinessDate(), today: Long = panamaDay()): Boolean {
    if (scheduleDays != null) return !results.isNullOrEmpty() && (resultDay == null || resultDay != currentDrawDay(today))
    val enteredAt = resultsEnteredAt ?: return false
    return !results.isNullOrEmpty() && getBusinessDateForTimestamp(enteredAt) < businessDate
}

fun Draw.withoutStaleResults(businessDate: String = getBusinessDate()): Draw =
    if (hasStaleResults(businessDate)) copy(results = null, resultsEnteredAt = null, resultDay = null) else this

/** "1ro", "2do", "3ro"... (labels for result inputs). */
fun getPrizePositionLabel(index: Int): String = PRIZE_POSITION_LABELS.getOrNull(index) ?: "${index + 1}mo"

/** "1er", "2do", "3er"... (winningPosition values stored in entries). */
fun getWinningPosition(index: Int): String = WINNING_POSITIONS.getOrNull(index) ?: "10mo"

enum class PlayKind { CHANCE, BILLETE, BILLETE_EXTRA }

/** Digits of [result] compared with a play: first or last [digitCount] digits depending on draw rules. */
fun getResultDigitsForPlay(draw: Draw, result: String, digitCount: Int, play: PlayKind, prizeIndex: Int = 0): String {
    val rule = if (draw.isSpecial) draw.specialPrizeRules?.getOrNull(prizeIndex) else null
    val position = if (draw.isSpecial) {
        when (play) {
            PlayKind.CHANCE -> rule?.chanceSegment.nonEmpty() ?: draw.chanceMatchPosition.nonEmpty() ?: "last"
            PlayKind.BILLETE -> rule?.billeteSegment.nonEmpty() ?: draw.billeteMatchPosition.nonEmpty() ?: "last"
            PlayKind.BILLETE_EXTRA -> rule?.billeteExtraSegment.nonEmpty() ?: "last"
        }
    } else {
        "last"
    }
    return if (position == "first") jsSlice(result, 0, digitCount) else jsSlice(result, -digitCount)
}

private fun String?.nonEmpty(): String? = this?.takeIf { it.isNotEmpty() }
