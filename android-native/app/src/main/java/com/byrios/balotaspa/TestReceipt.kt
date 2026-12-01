package com.byrios.balotaspa

internal val paperColumns = mapOf(48 to 28, 58 to 32, 72 to 42, 76 to 44, 80 to 48, 112 to 64)

internal fun testReceipt(paperWidth: Int): ByteArray {
    val columns = requireNotNull(paperColumns[paperWidth]) { "Ancho de papel no compatible" }
    val text = "BALOTASPA\nPRUEBA DE IMPRESION\n${"-".repeat(columns)}\nPapel: $paperWidth mm\n\n\n"
    return byteArrayOf(0x1b, 0x40) + text.toByteArray(Charsets.US_ASCII)
}
