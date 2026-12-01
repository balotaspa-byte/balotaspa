package com.byrios.balotaspa

import org.junit.Assert.assertEquals
import org.junit.Test

class LoginIdentityTest {
    @Test
    fun mapsUsernamesToTheirAuthenticationAddresses() {
        assertEquals("admin@example.test", loginEmailForUsername(" Admin01 ", "Admin@Example.Test"))
        assertEquals("vendedor1@lottopro.system", loginEmailForUsername(" Vendedor1 ", ""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmailInput() {
        loginEmailForUsername("user@example.test", "admin@example.test")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingAdminConfiguration() {
        loginEmailForUsername("admin01", "")
    }
}
