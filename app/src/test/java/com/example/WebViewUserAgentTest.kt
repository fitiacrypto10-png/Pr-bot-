package com.example

import com.example.browser.RestrictedWebViewFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewUserAgentTest {

    @Test
    fun stripsOnlyWebViewMarkersWhilePreservingRealChromeAndAndroidVersion() {
        val raw = "Mozilla/5.0 (Linux; Android 11; Redmi Note 10 Build/RKQ1.201022.002; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"

        val cleaned = RestrictedWebViewFactory.sanitizeWebViewUserAgent(raw)

        assertFalse(cleaned.contains("; wv"))
        assertFalse(cleaned.contains("Version/4.0"))
        assertTrue(cleaned.contains("Android 11"))
        assertTrue(cleaned.contains("Chrome/131.0.6778.135"))
        assertTrue(cleaned.contains("Mobile Safari/537.36"))
    }

    @Test
    fun handlesNullAndBlankUserAgentSafely() {
        assertEquals("", RestrictedWebViewFactory.sanitizeWebViewUserAgent(null))
        assertEquals("", RestrictedWebViewFactory.sanitizeWebViewUserAgent("   "))
    }
}
