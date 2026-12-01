package com.byrios.balotaspa.print

/** Thermal paper widths supported by the web (utils/thermalReceipt.ts). */
val THERMAL_PAPER_WIDTHS = listOf(48, 58, 72, 76, 80, 112)

/** Printable dots per paper width (printerService.printWebBluetoothImage). */
val PAPER_DOTS = mapOf(48 to 320, 58 to 384, 72 to 512, 76 to 512, 80 to 576, 112 to 832)

/** Port of utils/escposRaster.ts: GS v 0 raster image + feed + cut. */
fun encodeEscPosRaster(argb: IntArray, width: Int, height: Int, threshold: Int = 168): ByteArray {
    require(width >= 1 && height >= 1 && argb.size >= width * height) { "Imagen raster inválida." }
    val rowBytes = (width + 7) / 8
    val pixels = ByteArray(rowBytes * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val color = argb[y * width + x]
            val alpha = (color ushr 24) and 0xff
            val red = (color shr 16) and 0xff
            val green = (color shr 8) and 0xff
            val blue = color and 0xff
            val luminance = 0.299 * red + 0.587 * green + 0.114 * blue
            if (alpha > 127 && luminance < threshold) {
                val index = y * rowBytes + x / 8
                pixels[index] = (pixels[index].toInt() or (0x80 ushr (x % 8))).toByte()
            }
        }
    }
    val header = byteArrayOf(
        0x1b, 0x40,
        0x1d, 0x76, 0x30, 0x00,
        (rowBytes and 0xff).toByte(), ((rowBytes shr 8) and 0xff).toByte(),
        (height and 0xff).toByte(), ((height shr 8) and 0xff).toByte(),
    )
    val footer = byteArrayOf(0x0a, 0x0a, 0x0a, 0x1d, 0x56, 0x42, 0x00)
    return header + pixels + footer
}

/** Port of printerService.buildEscPosBytes (plain text, accents stripped). */
fun encodeEscPosText(text: String): ByteArray {
    val body = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
    val bytes = body.map { char -> if (char.code < 256) char.code.toByte() else 63.toByte() }.toByteArray()
    return byteArrayOf(0x1b, 0x40) + bytes + byteArrayOf(0x0a, 0x0a, 0x0a, 0x1d, 0x56, 0x42, 0x00)
}
