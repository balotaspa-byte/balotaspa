package com.byrios.balotaspa.core

data class ExcessRow(val number: String, val pieces: Double)

/**
 * Pieces sold above [threshold] per number. When a [baseline] (registered cut) exists for a number,
 * the excess starts at max(threshold, baseline). Returns an empty map when no valid threshold is set.
 */
fun calculateExcess(
    salesByNumber: Map<String, Double>,
    threshold: Double?,
    baseline: Map<String, Double>? = null,
): Map<String, Double> {
    if (threshold == null || !threshold.isFinite() || threshold < 0) return emptyMap()
    val result = LinkedHashMap<String, Double>()
    salesByNumber.forEach { (number, pieces) ->
        val registered = baseline?.get(number)
        val startAt = if (registered != null && registered.isFinite() && registered >= 0) maxOf(threshold, registered) else threshold
        val excess = toFixed2(pieces - startAt)
        if (excess > 0) result[number] = excess
    }
    return result
}

fun formatExcessText(drawName: String, drawTime: String, rows: List<ExcessRow>): String =
    (listOf("$drawName $drawTime".trim()) + rows.map { "${it.number}-${jsNumberToString(it.pieces)}" }).joinToString("\n")

/**
 * Umbral que se aplica a un reporte: el propio del usuario (> 0) y, si no tiene, el del sorteo.
 * Null = no hay excedente que calcular.
 */
fun effectiveExcessThreshold(ownerThreshold: Double?, drawThreshold: Double?): Double? =
    ownerThreshold?.takeIf { it.isFinite() && it > 0 } ?: drawThreshold?.takeIf { it.isFinite() && it >= 0 }

/**
 * Piezas que se quedan al quitar el excedente: cada número cuenta hasta [threshold].
 * No depende del corte registrado, que solo decide qué excedente falta por reportar.
 */
fun piecesWithoutExcess(pieces: Double, threshold: Double?): Double =
    if (threshold == null || !threshold.isFinite() || threshold < 0 || pieces <= threshold) pieces else threshold

internal val Entry.chanceCoverageNumber: String get() = if (number.length == 4) number.takeLast(2) else number

/** Misma proporción para el importe, premio y comisión de cada jugada del vendedor y número. */
internal fun coveredChanceShare(totalPieces: Double, threshold: Double?): Double =
    if (totalPieces > 0) piecesWithoutExcess(totalPieces, threshold) / totalPieces else 1.0

/** [salesByNumber] sin excedente; los números que quedan en cero desaparecen. */
fun salesWithoutExcess(salesByNumber: Map<String, Double>, threshold: Double?): Map<String, Double> {
    val result = LinkedHashMap<String, Double>()
    salesByNumber.forEach { (number, pieces) ->
        val kept = piecesWithoutExcess(pieces, threshold)
        if (kept > 0) result[number] = kept
    }
    return result
}
