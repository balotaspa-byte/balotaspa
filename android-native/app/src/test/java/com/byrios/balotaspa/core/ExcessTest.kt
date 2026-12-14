package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExcessTest {
    @Test
    fun formatsTheExcessReport() {
        assertEquals("Sorteo 1:00 PM\n71-2", formatExcessText("Sorteo", "1:00 PM", listOf(ExcessRow("71", 2.0))))
        assertEquals("Sorteo\n05-0.5", formatExcessText("Sorteo", "", listOf(ExcessRow("05", 0.5))))
    }

    @Test
    fun theUsersExcessThresholdSurvivesFirestore() {
        val user = AppUser(id = "u1", name = "Ana", username = "ana", role = UserRole.VENDEDOR, excessThreshold = 25.0)
        val saved = user.toFirestore()
        assertEquals(25.0, (saved["excessThreshold"] as Number).toDouble(), 0.0)
        assertEquals(25.0, appUserFromMap("u1", saved)!!.excessThreshold!!, 0.0)

        assertFalse(AppUser(id = "u2", name = "B", username = "b", role = UserRole.VENDEDOR).toFirestore().containsKey("excessThreshold"))
        val base = mapOf("name" to "Ana", "username" to "ana", "role" to "vendedor")
        assertNull(appUserFromMap("u3", base + ("excessThreshold" to 0))!!.excessThreshold)
        assertNull(appUserFromMap("u4", base + ("excessThreshold" to -3))!!.excessThreshold)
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
