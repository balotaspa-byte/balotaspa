package com.byrios.balotaspa.core

data class ExcessRow(val number: String, val pieces: Double)

fun formatExcessText(drawName: String, drawTime: String, rows: List<ExcessRow>): String =
    (listOf("$drawName $drawTime".trim()) + rows.map { "${it.number}-${jsNumberToString(it.pieces)}" }).joinToString("\n")

internal val Entry.chanceCoverageNumber: String get() = if (number.length == 4) number.takeLast(2) else number
