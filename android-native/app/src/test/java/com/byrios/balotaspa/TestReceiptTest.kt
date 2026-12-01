package com.byrios.balotaspa

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TestReceiptTest {
    @Test
    fun generatesEscPosTestForBothPaperSizes() {
        for ((width, columns) in listOf(48 to 28, 58 to 32, 72 to 42, 76 to 44, 80 to 48, 112 to 64)) {
            val receipt = testReceipt(width)
            assertArrayEquals(byteArrayOf(0x1b, 0x40), receipt.copyOfRange(0, 2))
            val text = receipt.copyOfRange(2, receipt.size).toString(Charsets.US_ASCII)
            assertTrue(text.contains("-".repeat(columns) + "\n"))
            assertTrue(text.contains("Papel: $width mm"))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedPaperSize() {
        testReceipt(57)
    }
}
