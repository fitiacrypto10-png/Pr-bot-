package com.example

import com.example.multiprocess.BackgroundGuide
import com.example.multiprocess.IsolatedBotContract
import com.example.multiprocess.IsolatedBotRunState
import com.example.multiprocess.IsolatedOverlayMode
import com.example.multiprocess.IsolatedSlotSnapshot
import com.example.multiprocess.MemGov
import com.example.multiprocess.MemGovState
import com.example.multiprocess.WebBrowser1
import com.example.multiprocess.WebBrowser2
import com.example.multiprocess.WebBrowser3
import com.example.multiprocess.WebBrowser4
import com.example.service.WebBot1
import com.example.service.WebBot2
import com.example.service.WebBot3
import com.example.service.WebBot4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiProcessIsolationTest {

    private fun readFile(relPath: String): String {
        val f = File(relPath)
        val resolved = if (f.exists()) f else File("app/$relPath")
        assertTrue("$relPath must exist", resolved.exists())
        return resolved.readText()
    }

    @Test
    fun mapsAllFourProcessesAndMainUiToDistinctDataDirectories() {
        val pkg = "com.aistudio.prscriptbrowser.vqktnm"
        assertEquals("wb1", IsolatedBotContract.dataDirectorySuffixForProcess("$pkg:wb1"))
        assertEquals("wb2", IsolatedBotContract.dataDirectorySuffixForProcess("$pkg:wb2"))
        assertEquals("wb3", IsolatedBotContract.dataDirectorySuffixForProcess("$pkg:wb3"))
        assertEquals("wb4", IsolatedBotContract.dataDirectorySuffixForProcess("$pkg:wb4"))
        assertEquals("main_ui", IsolatedBotContract.dataDirectorySuffixForProcess(pkg))
        assertEquals("main_ui", IsolatedBotContract.dataDirectorySuffixForProcess(null))

        assertEquals(WebBot1::class.java, IsolatedBotContract.serviceClassFor(1))
        assertEquals(WebBot2::class.java, IsolatedBotContract.serviceClassFor(2))
        assertEquals(WebBot3::class.java, IsolatedBotContract.serviceClassFor(3))
        assertEquals(WebBot4::class.java, IsolatedBotContract.serviceClassFor(4))

        assertEquals(WebBrowser1::class.java, IsolatedBotContract.activityClassFor(1))
        assertEquals(WebBrowser2::class.java, IsolatedBotContract.activityClassFor(2))
        assertEquals(WebBrowser3::class.java, IsolatedBotContract.activityClassFor(3))
        assertEquals(WebBrowser4::class.java, IsolatedBotContract.activityClassFor(4))
    }

    @Test
    fun stateBroadcastRoundTripsCleanly() {
        val ctx = RuntimeEnvironment.getApplication()
        val original = IsolatedSlotSnapshot(
            slotIndex = 3,
            label = "Compte 3",
            processSuffix = ":wb3",
            dataDirSuffix = "wb3",
            pid = 12345,
            isolated = true,
            runState = IsolatedBotRunState.MEM_YIELD,
            tasksDone = 18,
            tasksTarget = 45,
            prConnected = true,
            igConnected = true,
            manualActive = false,
            memFreeMb = 380,
            memGovState = MemGovState.YIELD,
            overlayMode = IsolatedOverlayMode.MINI_1PX,
            overlayAttached = true,
            statusMessage = "Mémoire basse — veille",
            lastHeartbeatMs = 999_999L,
            recentLogs = listOf("log1", "log2"),
        )
        val intent = IsolatedBotContract.buildStateBroadcast(ctx, original)
        val parsed = IsolatedBotContract.parseStateBroadcast(intent)
        assertNotNull(parsed)
        assertEquals(original, parsed)
    }

    @Test
    fun memGovPreventsOscillationAndProtectsSlot1() {
        val govSlot3 = MemGov(slotIndex = 3)
        // Two bad samples must not yield yet (BAD_SAMPLES = 3)
        assertEquals(MemGovState.NONE, govSlot3.sample(availRamMb = 500, isLowMemory = false, activeBotsCount = 3, nowMs = 1_000L))
        assertEquals(MemGovState.NONE, govSlot3.sample(availRamMb = 500, isLowMemory = false, activeBotsCount = 3, nowMs = 2_000L))
        // Third bad sample on slot 3 with 3 active bots triggers YIELD (proactive +150 MB margin)
        assertEquals(MemGovState.YIELD, govSlot3.sample(availRamMb = 500, isLowMemory = false, activeBotsCount = 3, nowMs = 3_000L))

        // Healthy RAM for < CALM_MS or < MIN_HOLD_MS keeps yielding
        assertEquals(MemGovState.YIELD, govSlot3.sample(availRamMb = 1_200, isLowMemory = false, activeBotsCount = 3, nowMs = 4_000L))
        assertEquals(MemGovState.YIELD, govSlot3.sample(availRamMb = 1_200, isLowMemory = false, activeBotsCount = 3, nowMs = 10_000L))
        // After both MIN_HOLD_MS (12s) and CALM_MS (15s), emits RELEASE
        assertEquals(MemGovState.RELEASE, govSlot3.sample(availRamMb = 1_200, isLowMemory = false, activeBotsCount = 3, nowMs = 20_000L))

        // Slot 1 (Principal) stays running at 500 MB free while slot 3 yielded
        val govSlot1 = MemGov(slotIndex = 1)
        assertEquals(MemGovState.NONE, govSlot1.sample(availRamMb = 500, isLowMemory = false, activeBotsCount = 3, nowMs = 1_000L))
        assertEquals(MemGovState.NONE, govSlot1.sample(availRamMb = 500, isLowMemory = false, activeBotsCount = 3, nowMs = 2_000L))
        assertEquals(MemGovState.NONE, govSlot1.sample(availRamMb = 500, isLowMemory = false, activeBotsCount = 3, nowMs = 3_000L))

        // Critical trim triggers immediate YIELD
        assertEquals(MemGovState.YIELD, govSlot1.notifyTrimMemory(isCritical = true, nowMs = 5_000L))
    }

    @Test
    fun manifestDeclaresAllFourIsolatedProcessesAndApplicationGuard() {
        val manifest = readFile("src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:name=\".PrSryApplication\""))
        assertTrue(manifest.contains("FOREGROUND_SERVICE_SPECIAL_USE"))
        for (i in 1..4) {
            assertTrue("Missing WebBot$i service", manifest.contains("android:name=\".service.WebBot$i\""))
            assertTrue("Missing WebBrowser$i activity", manifest.contains("android:name=\".multiprocess.WebBrowser$i\""))
            assertTrue("Missing :wb$i process", manifest.contains("android:process=\":wb$i\""))
            assertTrue("Missing .wb$i taskAffinity", manifest.contains("android:taskAffinity=\".wb$i\""))
        }

        val appSrc = readFile("src/main/java/com/example/PrSryApplication.kt")
        assertTrue("setDataDirectorySuffix must be guarded by API 28+", appSrc.contains("Build.VERSION_CODES.P"))
        assertTrue("PrSryApplication must invoke WebView.setDataDirectorySuffix", appSrc.contains("WebView.setDataDirectorySuffix(suffix)"))

        val brainHtml = readFile("src/main/assets/webbrain/brain.html")
        assertTrue(brainHtml.contains("window.Brain"))
        assertTrue(brainHtml.contains("setManual"))
        assertTrue(brainHtml.contains("setMem"))
        assertTrue(brainHtml.contains("nudge"))
    }

    @Test
    fun backgroundGuideSupportsMajorOemSkins() {
        assertTrue(BackgroundGuide.forManufacturer("Xiaomi").brandTitle.contains("Xiaomi"))
        assertTrue(BackgroundGuide.forManufacturer("HUAWEI").brandTitle.contains("Huawei"))
        assertTrue(BackgroundGuide.forManufacturer("OnePlus").brandTitle.contains("OnePlus"))
        assertTrue(BackgroundGuide.forManufacturer("Samsung").brandTitle.contains("Samsung"))
        assertTrue(BackgroundGuide.forManufacturer("vivo").brandTitle.contains("Vivo"))
        assertTrue(BackgroundGuide.forManufacturer("Unknown").steps.isNotEmpty())
    }

    @Test
    fun doesNotEagerlyPingStoppedProcessesOnRegister() {
        val controllerSrc = readFile("src/main/java/com/example/multiprocess/MultiProcessBotController.kt")
        assertTrue("register() must call pingRunningSlotsOnly() instead of spawning all 4 processes", controllerSrc.contains("pingRunningSlotsOnly()"))
        val webHostSrc = readFile("src/main/java/com/example/multiprocess/WebHost.kt")
        assertTrue("attachToActivity must not force invisible overlay", webHostSrc.contains("ensureInitialized(attachOverlay = false)"))
    }
}
