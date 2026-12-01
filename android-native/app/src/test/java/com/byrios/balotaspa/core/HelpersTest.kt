package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpersTest {
    @Test
    fun formatsTwentyFourHourTimesAsAmPm() {
        assertEquals("11:00 PM", formatAMPM("23:00"))
        assertEquals("12:05 AM", formatAMPM("00:05"))
        assertEquals("12:30 PM", formatAMPM("12:30"))
        assertEquals("9:15 AM", formatAMPM("09:15"))
        assertEquals("", formatAMPM(""))
    }

    @Test
    fun convertsBetweenTimesAndMinutes() {
        assertEquals(810, timeToMinutes("13:30"))
        assertEquals("13:30", minutesToTime(810))
        assertEquals("00:05", minutesToTime(5))
    }

    @Test
    fun formatsCurrencyWithUsGroupingAndTwoDecimals() {
        assertEquals("1,234.50", formatCurrency(1234.5))
        assertEquals("0.00", formatCurrency(0.0))
        assertEquals("1,000,000.00", formatCurrency(1_000_000.0))
    }

    @Test
    fun roundsLikeJavaScriptToFixed() {
        assertEquals(0.35, toFixed2(3.5 * 0.1), 0.0)
        assertEquals(0.2, toFixed2(0.3 - 0.1), 0.0)
        assertEquals(1.0, toFixed2(1.005), 0.0)
        assertEquals("2", jsNumberToString(2.0))
        assertEquals("0.25", jsNumberToString(0.25))
    }

    @Test
    fun buildsCustomerDisplayNames() {
        assertEquals("JUAN PÉREZ", getCustomerDisplayName("  juan pérez ", 5))
        assertEquals("CLIENTE GENERAL 0007", getCustomerDisplayName("", 7))
        assertEquals("CLIENTE GENERAL 2345", getCustomerDisplayName(null, null, "ab-c12345"))
        assertEquals("CLIENTE GENERAL", getCustomerDisplayName(null, null, null))
    }

    @Test
    fun normalizesAndFormatsPales() {
        assertEquals("12-34", normalizePale("3412"))
        assertEquals("12-34", normalizePale("34-12"))
        assertEquals("123", normalizePale("123"))
        assertEquals("34-12", formatPaleAsEntered("3412"))
        assertEquals("12" to "34", getPaleParts("34-12"))
        assertNull(getPaleParts("12"))
    }

    @Test
    fun formatsPlaysForDisplay() {
        assertEquals("34-12", formatPlayNumberForDisplay("3412", GameType.PALE))
        assertEquals("34-12", formatPlayNumberForDisplay("3412", "PALE"))
        assertEquals("1234", formatPlayNumberForDisplay("1234", GameType.BILLETE))
        assertEquals("PL", getPlayTypeAbbreviation(GameType.PALE))
        assertEquals("BL", getPlayTypeAbbreviation(GameType.BILLETE))
        assertEquals("BE", getPlayTypeAbbreviation(GameType.BILLETE_ESPECIAL))
        assertEquals("CH", getPlayTypeAbbreviation(GameType.CHANCE))
    }

    @Test
    fun normalizesUserRoles() {
        assertEquals(UserRole.CEO, normalizeUserRole(" CEO "))
        assertEquals(UserRole.VENDEDOR, normalizeUserRole("Vendedor"))
        assertEquals(null, normalizeUserRole("LÍDER"))
        assertEquals(null, normalizeUserRole("USUARIO"))
        assertNull(normalizeUserRole("admin"))
        assertNull(normalizeUserRole(3))
        assertEquals("Rol no reconocido", getUserRoleLabel(null))
    }

    @Test
    fun mapsRememberedIdentitiesBackToUsernames() {
        assertEquals("admin01", rememberedUsername("OWNER@example.com", "owner@example.com"))
        assertEquals("vendedor01", rememberedUsername("vendedor01@lottopro.system", null))
        assertEquals("vendedor01", rememberedUsername(" Vendedor01 ", "owner@example.com"))
    }

    @Test
    fun generatesSellerIdsWithSixUppercaseAlphanumerics() {
        assertTrue(Regex("^[A-Z0-9]{6}$").matches(generateSellerId()))
    }
}
