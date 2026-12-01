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
