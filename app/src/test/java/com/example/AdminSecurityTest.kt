package com.example

import com.example.browser.AdminSecurity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminSecurityTest {

    @Test
    fun acceptsOnlyValidAdminPassword() {
        assertTrue(AdminSecurity.verifyPassword("Francomichel123#"))
        assertFalse(AdminSecurity.verifyPassword(""))
        assertFalse(AdminSecurity.verifyPassword("francomichel123#"))
        assertFalse(AdminSecurity.verifyPassword("Francomichel123"))
        assertFalse(AdminSecurity.verifyPassword("Francomichel123# "))
        assertFalse(AdminSecurity.verifyPassword("admin123"))
    }
}
