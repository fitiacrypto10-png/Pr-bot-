package com.example

import com.example.browser.AutoTaskEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoTaskEngineJsonTest {

    @Test
    fun decodesDoubleEncodedWebViewStringResult() {
        val raw = "\"{\\\"r\\\":\\\"link\\\",\\\"u\\\":\\\"https://www.instagram.com/example/\\\"}\""
        val obj = AutoTaskEngine.decodeJsJsonResult(raw)
        assertNotNull(obj)
        assertEquals("link", obj?.optString("r"))
        assertEquals("https://www.instagram.com/example/", obj?.optString("u"))
    }

    @Test
    fun decodesRateLimitAndStatsJson() {
        val raw = "\"{\\\"r\\\":\\\"clicked\\\",\\\"rate\\\":true}\""
        val obj = AutoTaskEngine.decodeJsJsonResult(raw)
        assertNotNull(obj)
        assertEquals("clicked", obj?.optString("r"))
        assertTrue(obj?.optBoolean("rate") == true)
    }

    @Test
    fun returnsNullOnEmptyOrNullLiteral() {
        assertNull(AutoTaskEngine.decodeJsJsonResult(null))
        assertNull(AutoTaskEngine.decodeJsJsonResult("null"))
        assertNull(AutoTaskEngine.decodeJsJsonResult(""))
    }

    @Test
    fun batchLimitAndCooldownConstantsMatchSpecification() {
        assertEquals(50, AutoTaskEngine.BATCH_TASK_LIMIT)
        assertEquals(900, AutoTaskEngine.BATCH_COOLDOWN_SECONDS)
    }

    @Test
    fun formatCountdownMmSsFormatsCorrectly() {
        assertEquals("15:00", AutoTaskEngine.formatCountdownMmSs(900))
        assertEquals("01:05", AutoTaskEngine.formatCountdownMmSs(65))
        assertEquals("00:00", AutoTaskEngine.formatCountdownMmSs(0))
        assertEquals("00:00", AutoTaskEngine.formatCountdownMmSs(-10))
    }
}

