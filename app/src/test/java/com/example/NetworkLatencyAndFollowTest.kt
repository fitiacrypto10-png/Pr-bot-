package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.browser.NetworkLatencyMonitor
import com.example.browser.NetworkQuality
import com.example.browser.VerifySpeedMode
import com.example.data.SessionPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NetworkLatencyAndFollowTest {

    @Test
    fun calculatesAdaptiveDelaysByNetworkMsAndSpeedMode() {
        val fastHigh = NetworkLatencyMonitor.computeTimings(latencyMs = 90, speedMode = VerifySpeedMode.HIGH)
        val fastAuto = NetworkLatencyMonitor.computeTimings(latencyMs = 90, speedMode = VerifySpeedMode.AUTO)
        val slowAuto = NetworkLatencyMonitor.computeTimings(latencyMs = 850, speedMode = VerifySpeedMode.AUTO)
        val verySlowSafe = NetworkLatencyMonitor.computeTimings(latencyMs = 1500, speedMode = VerifySpeedMode.SAFE)

        assertTrue("High speed must be faster than Auto on same network", fastHigh.estimatedConfirmTotalMs < fastAuto.estimatedConfirmTotalMs)
        assertTrue("High speed PR wait must be faster than Auto", fastHigh.prVerifyWaitMs < fastAuto.prVerifyWaitMs)
        assertTrue("Slow network must wait longer than fast network", slowAuto.estimatedConfirmTotalMs > fastAuto.estimatedConfirmTotalMs)
        assertTrue("Slow network PR wait must adapt upward", slowAuto.prVerifyWaitMs > fastAuto.prVerifyWaitMs)
        assertTrue("Slow network must allow more polls per follow attempt", slowAuto.maxConfirmPolls >= fastHigh.maxConfirmPolls)
        assertTrue("Very slow Safe mode must clamp within safe upper bounds", verySlowSafe.initialConfirmDelayMs <= 4_500L && verySlowSafe.stabilityCheckDelayMs <= 4_200L && verySlowSafe.prVerifyWaitMs <= 9_000L)
        assertEquals(3, fastHigh.maxFollowAttempts)
        assertEquals(3, slowAuto.maxFollowAttempts)
    }

    @Test
    fun classifiesNetworkQualityThresholdsAndModes() {
        assertEquals(NetworkQuality.EXCELLENT, NetworkQuality.fromLatencyMs(80))
        assertEquals(NetworkQuality.GOOD, NetworkQuality.fromLatencyMs(200))
        assertEquals(NetworkQuality.MODERATE, NetworkQuality.fromLatencyMs(450))
        assertEquals(NetworkQuality.SLOW, NetworkQuality.fromLatencyMs(780))
        assertEquals(NetworkQuality.VERY_SLOW, NetworkQuality.fromLatencyMs(1250))
        assertEquals(NetworkQuality.UNKNOWN, NetworkQuality.fromLatencyMs(null))
        assertEquals(VerifySpeedMode.HIGH, VerifySpeedMode.fromId("high"))
        assertEquals(VerifySpeedMode.SAFE, VerifySpeedMode.fromId("SAFE"))
        assertEquals(VerifySpeedMode.AUTO, VerifySpeedMode.fromId("unknown"))
    }

    @Test
    fun sessionPreferencesPersistSpeedModeAndLatencyAcrossClearAll() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SessionPreferences(context)
        assertEquals("auto", prefs.verifySpeedModeId)
        assertEquals(-1, prefs.lastMeasuredLatencyMs)

        prefs.verifySpeedModeId = "high"
        prefs.lastMeasuredLatencyMs = 215
        prefs.clearAll()

        assertEquals("high", prefs.verifySpeedModeId)
        assertEquals(215, prefs.lastMeasuredLatencyMs)
    }

    @Test
    fun followScriptsAndEngineEnforceAntiRevertToBlueConfirmation() {
        fun readFile(relPath: String): String {
            val f = File(relPath)
            val resolved = if (f.exists()) f else File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        val stateJs = readFile("src/main/assets/scripts/auto_ig_state.js")
        assertTrue("auto_ig_state.js must recognize Suivi(e)", stateJs.contains("Suivi(?:\\(e\\)|e)?"))
        assertTrue("auto_ig_state.js must detect in-flight pending spinner", stateJs.contains("state = 'pending'"))

        val followJs = readFile("src/main/assets/scripts/auto_ig_follow.js")
        assertTrue("auto_ig_follow.js must skip busy buttons", followJs.contains("aria-busy"))
        assertTrue("auto_ig_follow.js must recognize Suivi(e)", followJs.contains("Suivi(?:\\(e\\)|e)?"))

        val engineKt = readFile("src/main/java/com/example/browser/AutoTaskEngine.kt")
        assertTrue("AutoTaskEngine must call confirmFollowWithStabilityCheck", engineKt.contains("return confirmFollowWithStabilityCheck("))
        assertTrue("AutoTaskEngine must detect button reverting to blue", engineKt.contains("Bouton redevenu bleu (Suivre)"))
        assertTrue("AutoTaskEngine must use adaptive prVerifyWaitMs", engineKt.contains("currentAdaptiveTimings().prVerifyWaitMs"))
    }

    @Test
    fun adaptiveInstagramLoadAndRenderWaitProtectsSlowProfiles() {
        val fastHigh = NetworkLatencyMonitor.computeTimings(latencyMs = 90, speedMode = VerifySpeedMode.HIGH)
        val fastAuto = NetworkLatencyMonitor.computeTimings(latencyMs = 120, speedMode = VerifySpeedMode.AUTO)
        val slowAuto = NetworkLatencyMonitor.computeTimings(latencyMs = 900, speedMode = VerifySpeedMode.AUTO)
        val verySlowSafe = NetworkLatencyMonitor.computeTimings(latencyMs = 1600, speedMode = VerifySpeedMode.SAFE)

        // All modes must wait well beyond the old 8-10s premature cutoff.
        assertTrue(fastHigh.igPageLoadTimeoutMs >= 16_000L)
        assertTrue(fastAuto.igPageLoadTimeoutMs >= 20_000L)
        assertTrue(slowAuto.igPageLoadTimeoutMs > fastAuto.igPageLoadTimeoutMs)
        assertTrue(verySlowSafe.igPageLoadTimeoutMs <= 42_000L)

        // React button render wait must also exceed the old 8x250ms = 2s cutoff.
        assertTrue(fastHigh.igRenderWaitTimeoutMs >= 8_000L)
        assertTrue(fastAuto.igRenderWaitTimeoutMs >= 12_000L)
        assertTrue(slowAuto.igRenderWaitTimeoutMs > fastAuto.igRenderWaitTimeoutMs)
        assertTrue(verySlowSafe.igRenderWaitTimeoutMs <= 28_000L)

        // Verify URL-guarded early exit logic prevents acting on a previous profile's DOM.
        assertTrue(
            com.example.browser.AutoTaskEngine.shouldExitIgLoadWaitEarly(
                currentUrlKey = "instagram.com/target_user",
                targetUrlKey = "instagram.com/target_user",
                probeState = "follow",
                taskKind = "follow",
            )
        )
        assertTrue(
            com.example.browser.AutoTaskEngine.shouldExitIgLoadWaitEarly(
                currentUrlKey = "instagram.com/target_user",
                targetUrlKey = "instagram.com/target_user",
                probeState = "following",
                taskKind = "follow",
            )
        )
        assertTrue(
            !com.example.browser.AutoTaskEngine.shouldExitIgLoadWaitEarly(
                currentUrlKey = "instagram.com/old_user",
                targetUrlKey = "instagram.com/target_user",
                probeState = "follow",
                taskKind = "follow",
            )
        )
        assertTrue(
            !com.example.browser.AutoTaskEngine.shouldExitIgLoadWaitEarly(
                currentUrlKey = "instagram.com/target_user",
                targetUrlKey = "instagram.com/target_user",
                probeState = "unknown",
                taskKind = "follow",
            )
        )
        assertTrue(
            !com.example.browser.AutoTaskEngine.shouldExitIgLoadWaitEarly(
                currentUrlKey = "instagram.com/target_user",
                targetUrlKey = "instagram.com/target_user",
                probeState = "pending",
                taskKind = "follow",
            )
        )

        val f = File("src/main/java/com/example/browser/AutoTaskEngine.kt")
        val engineKt = (if (f.exists()) f else File("app/src/main/java/com/example/browser/AutoTaskEngine.kt")).readText()
        assertTrue("performInstagramTaskAction must use adaptive igPageLoadTimeoutMs", engineKt.contains("waited < loadTimings.igPageLoadTimeoutMs"))
        assertTrue("performInstagramTaskAction must use time-based igRenderWaitTimeoutMs", engineKt.contains("renderStartMs + loadTimings.igRenderWaitTimeoutMs"))
        assertTrue("performInstagramTaskAction must verify URL before early state probe", engineKt.contains("if (currentWebUrlKey == targetKey)"))
    }
}
