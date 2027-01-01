package com.example

import com.example.browser.MultiAccountDiagnostics
import com.example.browser.MultiCapacityLevel
import com.example.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiAccountDiagnosticsTest {

    @Test
    fun evaluatesPhoneCapacityTiersAccurately() {
        val noProfile = MultiAccountDiagnostics.evaluate(
            totalRamMb = 8_192,
            availableRamMb = 4_000,
            cpuCores = 8,
            isLowRamDevice = false,
            isLowMemoryNow = false,
            multiProfileSupported = false,
        )
        assertEquals(1, noProfile.recommendedMaxParallel)
        assertEquals(MultiCapacityLevel.ISOLATION_UNAVAILABLE, noProfile.capacityLevel)
        assertNotNull(noProfile.warningForCount(2))

        val lowRam = MultiAccountDiagnostics.evaluate(
            totalRamMb = 2_048,
            availableRamMb = 600,
            cpuCores = 4,
            isLowRamDevice = true,
            isLowMemoryNow = false,
            multiProfileSupported = true,
        )
        assertEquals(1, lowRam.recommendedMaxParallel)
        assertEquals(MultiCapacityLevel.LIMITED, lowRam.capacityLevel)
        assertNull(lowRam.warningForCount(1))
        assertNotNull(lowRam.warningForCount(2))

        val midRange = MultiAccountDiagnostics.evaluate(
            totalRamMb = 4_096,
            availableRamMb = 1_400,
            cpuCores = 8,
            isLowRamDevice = false,
            isLowMemoryNow = false,
            multiProfileSupported = true,
        )
        assertEquals(2, midRange.recommendedMaxParallel)
        assertEquals(MultiCapacityLevel.MODERATE, midRange.capacityLevel)
        assertNull(midRange.warningForCount(2))
        assertNotNull(midRange.warningForCount(3))

        val flagship = MultiAccountDiagnostics.evaluate(
            totalRamMb = 8_192,
            availableRamMb = 3_600,
            cpuCores = 8,
            isLowRamDevice = false,
            isLowMemoryNow = false,
            multiProfileSupported = true,
        )
        assertEquals(3, flagship.recommendedMaxParallel)
        assertEquals(MultiCapacityLevel.OPTIMAL, flagship.capacityLevel)
        assertNull(flagship.warningForCount(3))
    }

    @Test
    fun multiAccountIsLockedAndStrictlyIsolated() {
        assertFalse("Multi-compte is enabled via isolated :wb1-:wb4 processes", MainViewModel.MULTI_ACCOUNT_LOCKED)

        fun readFile(relPath: String): String {
            val f = File(relPath)
            val resolved = if (f.exists()) f else File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        val store = readFile("src/main/java/com/example/data/CookieAccountStore.kt")
        assertTrue(
            "Temporary slots must never fall back to Principal CookieManager",
            store.contains("if (!isMultiProfileSupported()) {\n                // STRICT ISOLATION: never silently fall back to Principal's default CookieManager.\n                return null\n            }"),
        )

        val runner = readFile("src/main/java/com/example/browser/MultiSlotIgWebViewRunner.kt")
        assertTrue("Runner must serialize per-slot WebView calls with Mutex", runner.contains("mutexFor(slot).withLock"))
        assertTrue("Runner must wait using adaptive igPageLoadTimeoutMs", runner.contains("timings.igPageLoadTimeoutMs"))
        assertTrue("Runner must wait using time-based igRenderWaitTimeoutMs", runner.contains("timings.igRenderWaitTimeoutMs"))
        assertTrue("Runner must verify Follow stability instead of returning SUCCESS on click", runner.contains("confirmFollowInSlot("))
        assertTrue("Runner must verify URL before early state probe", runner.contains("if (currentKey == targetKey)"))
    }

    @Test
    fun validatesPrVerificationUrlAndHidesMultiAccountInCookieSheet() {
        val validRoot = MainViewModel.validatePrVerificationUrl("https://pr.social/verify-email?token=abc123")
        assertTrue(validRoot.isSuccess)
        assertEquals("https://pr.social/verify-email?token=abc123", validRoot.getOrNull())

        val validSub = MainViewModel.validatePrVerificationUrl("  https://www.pr.social/email/verify/xyz  ")
        assertTrue(validSub.isSuccess)
        assertEquals("https://www.pr.social/email/verify/xyz", validSub.getOrNull())

        assertTrue(MainViewModel.validatePrVerificationUrl("").isFailure)
        assertTrue(MainViewModel.validatePrVerificationUrl("   ").isFailure)
        assertTrue(MainViewModel.validatePrVerificationUrl("http://pr.social/verify-email").isFailure)
        assertTrue(MainViewModel.validatePrVerificationUrl("https://evil.com/verify-email").isFailure)
        assertTrue(MainViewModel.validatePrVerificationUrl("https://pr.social@evil.com/verify").isFailure)
        assertTrue(MainViewModel.validatePrVerificationUrl("https://instagram.com/accounts/login/").isFailure)

        val f = File("src/main/java/com/example/ui/components/CookieManagerDialog.kt")
        val resolved = if (f.exists()) f else File("app/src/main/java/com/example/ui/components/CookieManagerDialog.kt")
        assertTrue("CookieManagerDialog.kt must exist", resolved.exists())
        val dialogSrc = resolved.readText()
        assertTrue("Cookie sheet must be titled Connexion avec cookies", dialogSrc.contains("Connexion avec cookies"))
        assertFalse("Cookie sheet must not show multi-account UI", dialogSrc.contains("Multi-compte"))
        assertFalse("Cookie sheet must not show parallel runner UI", dialogSrc.contains("Exécution simultanée"))
        assertFalse("Cookie sheet must not show Navigateur 1/2 slots", dialogSrc.contains("MULTI_1") || dialogSrc.contains("MULTI_2"))
    }

    @Test
    fun supportsDirectCookieLoginWithoutMultiAccountUi() {
        fun readFile(relPath: String): String {
            val f = File(relPath)
            val resolved = if (f.exists()) f else File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        val vm = readFile("src/main/java/com/example/ui/MainViewModel.kt")
        assertTrue("openCookieManager must always open single-account cookie sheet", vm.contains("showCookieManager = true"))
        assertFalse("openCookieManager must not be gated behind donation dialog", vm.contains("fun openCookieManager(site: SiteTarget = SiteTarget.INSTAGRAM) {\n        if (MULTI_ACCOUNT_LOCKED)"))

        val gate = readFile("src/main/java/com/example/ui/screens/ConnectionGateScreen.kt")
        assertTrue("Gate screen must expose Connexion avec cookies", gate.contains("Connexion avec cookies"))
        assertFalse("Gate screen must not show Multi-compte option", gate.contains("Multi-compte"))

        val browser = readFile("src/main/java/com/example/ui/screens/BrowserScreen.kt")
        assertTrue("Browser menu must expose Connexion avec cookies", browser.contains("Connexion avec cookies"))
        assertFalse("Browser menu must not show Multi-compte option", browser.contains("Multi-compte"))
        assertFalse("Browser menu must not show Tout lancer en parallèle", browser.contains("Tout lancer en parallèle"))
    }

    @Test
    fun tiktokLoginIsDisabledAcrossViewModelAndUi() {
        assertFalse("TikTok login must be disabled", MainViewModel.TIKTOK_LOGIN_ENABLED)
        val ttOnlyState = com.example.ui.MainUiState(
            isPrSocialConnected = true,
            isInstagramConnected = false,
            isTiktokConnected = true,
        )
        assertFalse("TikTok alone must not unlock PR.SOCIAL browser when disabled", ttOnlyState.isPrincipalReady)
        assertEquals(1, ttOnlyState.connectedCount)
        assertEquals(0, ttOnlyState.connectedSocialCount)

        fun readFile(relPath: String): String {
            val f = File(relPath)
            val resolved = if (f.exists()) f else File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        val gate = readFile("src/main/java/com/example/ui/screens/ConnectionGateScreen.kt")
        assertFalse("Gate must not expose TikTok connect button", gate.contains("connect_tiktok_button"))

        val accounts = readFile("src/main/java/com/example/ui/screens/ConsoleAndAccountsScreen.kt")
        assertFalse("Accounts screen must not expose TikTok row", accounts.contains("domain = \"tiktok.com\""))

        val cookieSheet = readFile("src/main/java/com/example/ui/components/CookieManagerDialog.kt")
        assertFalse("Cookie sheet must not mention TikTok in subtitle", cookieSheet.contains("Instagram ou TikTok"))
        assertTrue("Cookie sheet must filter out TikTok saved profiles", cookieSheet.contains("it.site != SiteTarget.TIKTOK"))

        val browser = readFile("src/main/java/com/example/ui/screens/BrowserScreen.kt")
        assertFalse("Browser menu must not expose TikTok tab", browser.contains("menu_tab_tiktok"))

        val bubble = readFile("src/main/java/com/example/ui/components/LiquidGlassBubble.kt")
        assertFalse("Floating bubble must not expose TikTok pill", bubble.contains("label = \"TikTok\""))

        val mainActivity = readFile("src/main/java/com/example/MainActivity.kt")
        assertFalse("MainActivity must not render TikTokCookieDialog", mainActivity.contains("TikTokCookieDialog("))
    }
}

