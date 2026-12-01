package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of src/utils/excess.test.ts. */
class ExcessTest {
    @Test
    fun calculatesPiecesAboveTheThreshold() {
        assertEquals(mapOf("71" to 2.0), calculateExcess(mapOf("71" to 12.0, "72" to 10.0, "73" to 9.0), 10.0))
        assertEquals(mapOf("71" to 3.0), calculateExcess(mapOf("71" to 8.0), 5.0))
        assertEquals(mapOf("71" to 30.0), calculateExcess(mapOf("71" to 38.0), 5.0, mapOf("71" to 8.0)))
        assertEquals(mapOf("71" to 3.0), calculateExcess(mapOf("71" to 8.0), 5.0, mapOf("71" to 3.0)))
        assertEquals(emptyMap<String, Double>(), calculateExcess(mapOf("71" to 12.0), null))
        assertEquals(mapOf("71" to 0.2), calculateExcess(mapOf("71" to 0.3), 0.1))
        assertEquals(mapOf("00" to 2.0), calculateExcess(mapOf("00" to 2.0), 0.0))
    }

    @Test
    fun formatsTheExcessReport() {
        assertEquals("Sorteo 1:00 PM\n71-2", formatExcessText("Sorteo", "1:00 PM", listOf(ExcessRow("71", 2.0))))
        assertEquals("Sorteo\n05-0.5", formatExcessText("Sorteo", "", listOf(ExcessRow("05", 0.5))))
    }

    @Test
    fun detectsExcessOnlyDrawChanges() {
        val draw = Draw(id = "draw", digitsMode = 2, results = listOf("12", "34", "56"), excessThreshold = 5.0)
        assertTrue(isExcessOnlyDrawChange(draw, draw.copy(excessBaseline = mapOf("global" to mapOf("71" to 8.0)))))
        assertTrue(isExcessOnlyDrawChange(draw, draw.copy(excessThreshold = 6.0)))
        assertFalse(isExcessOnlyDrawChange(draw, draw.copy(results = listOf("71", "34", "56"))))
        assertFalse(isExcessOnlyDrawChange(draw, draw.copy(digitsMode = 4)))
        assertFalse(isExcessOnlyDrawChange(null, draw))
    }
}
