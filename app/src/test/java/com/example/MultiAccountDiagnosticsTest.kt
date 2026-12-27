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
    fun multiAccountTestBuildIsUnlockedAndStrictlyIsolated() {
        assertFalse("Multi-compte must be unlocked for test build", MainViewModel.MULTI_ACCOUNT_LOCKED)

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
    fun validatesPrVerificationUrlAndScopesInputToMultiAccountOnly() {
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
        val tempStart = dialogSrc.indexOf("if (inspectedSlot.isTemporary)")
        val elseStart = dialogSrc.indexOf("} else {\n                // Compte Principal", tempStart)
        val fieldIdx = dialogSrc.indexOf("Vérification email PR.SOCIAL (Gmail)")
        assertTrue("Verification URL field must exist", fieldIdx > 0)
        assertTrue(
            "Verification URL field must appear strictly inside if (inspectedSlot.isTemporary) and never in Principal",
            tempStart in 0 until fieldIdx && fieldIdx < elseStart,
        )
    }

    @Test
    fun supportsNormalLoginWithoutCookiesInMultiAccount() {
        fun readFile(relPath: String): String {
            val f = File(relPath)
            val resolved = if (f.exists()) f else File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        val store = readFile("src/main/java/com/example/data/CookieAccountStore.kt")
        assertTrue(
            "CookieAccountStore must detect live session cookies from isolated multi-slot profiles",
            store.contains("fun syncLiveSlotSessionIfDetected("),
        )
        assertTrue(
            "buildSlotStatus must check live isolated CookieManager for manual logins",
            store.contains("val isPr = prPairs.isNotEmpty() || prLiveAuth") &&
                store.contains("val isIg = igPairs.isNotEmpty() || igLiveAuth"),
        )

        val vm = readFile("src/main/java/com/example/ui/MainViewModel.kt")
        assertTrue("MainViewModel must expose openMultiSlotLogin", vm.contains("fun openMultiSlotLogin(slot: BrowserSlot, site: SiteTarget)"))
        assertTrue(
            "onPageFinishedInBrowser must only flag expiration when a saved session existed",
            vm.contains("if (hasSavedSession && !alreadyFlagged)"),
        )
        assertTrue(
            "onPageFinishedInBrowser must sync live session cookies after manual login",
            vm.contains("cookieStore.syncLiveSlotSessionIfDetected(currentSlot, site, sessionPrefs)"),
        )

        val dialog = readFile("src/main/java/com/example/ui/components/CookieManagerDialog.kt")
        assertTrue(
            "Multi-compte must provide normal login buttons for both PR.SOCIAL and Instagram",
            dialog.contains("onOpenMultiSlotLogin(slot, SiteTarget.PR_SOCIAL)") &&
                dialog.contains("onOpenMultiSlotLogin(slot, SiteTarget.INSTAGRAM)"),
        )
    }
}
