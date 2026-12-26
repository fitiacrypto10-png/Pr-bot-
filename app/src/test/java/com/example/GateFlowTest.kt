package com.example

import com.example.data.BrowserSlot
import com.example.data.BrowserSlotStatus
import com.example.service.CreatorLinks
import com.example.ui.MainUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GateFlowTest {

    @Test
    fun creatorFacebookUrlMatchesRequestedProfile() {
        assertEquals(
            "https://www.facebook.com/profile.php?id=61597578556501",
            CreatorLinks.FACEBOOK_URL,
        )
    }

    @Test
    fun gateStartsLockedUntilBothAccountsConnect() {
        val initial = MainUiState()
        assertFalse(initial.isBrowserUnlocked)
        assertFalse(initial.canUnlockBrowser)

        val onlyPr = initial.copy(isPrSocialConnected = true)
        assertFalse(onlyPr.canUnlockBrowser)

        val onlyIg = initial.copy(isInstagramConnected = true)
        assertFalse(onlyIg.canUnlockBrowser)

        val bothConnected = initial.copy(
            isPrSocialConnected = true,
            isInstagramConnected = true,
        )
        assertTrue(bothConnected.canUnlockBrowser)
        assertFalse(bothConnected.isBrowserUnlocked)
        assertEquals(1, bothConnected.connectedSocialCount)
        assertEquals(2, bothConnected.connectedCount)
    }

    @Test
    fun readyMultiCookieBrowserUnlocksHomeAndSelectsEffectiveStartSlot() {
        val multi1Ready = BrowserSlotStatus(
            slot = BrowserSlot.MULTI_1,
            isPrConnected = true,
            isIgConnected = true,
        )
        val multi2Incomplete = BrowserSlotStatus(
            slot = BrowserSlot.MULTI_2,
            isPrConnected = true,
            isIgConnected = false,
        )
        val stateWithMulti = MainUiState(
            isPrSocialConnected = false,
            isInstagramConnected = false,
            activeBrowserSlot = BrowserSlot.PRINCIPAL,
            slotStatuses = mapOf(
                BrowserSlot.MULTI_1 to multi1Ready,
                BrowserSlot.MULTI_2 to multi2Incomplete,
            ),
        )
        if (com.example.ui.MainViewModel.MULTI_ACCOUNT_LOCKED) {
            assertFalse(stateWithMulti.canUnlockBrowser)
            assertEquals(BrowserSlot.PRINCIPAL, stateWithMulti.effectiveStartSlot)
            assertTrue(stateWithMulti.readySlots.isEmpty())
        } else {
            assertTrue(stateWithMulti.canUnlockBrowser)
            assertEquals(BrowserSlot.MULTI_1, stateWithMulti.effectiveStartSlot)
        }
        assertEquals(1, stateWithMulti.readyMultiCount)
        assertEquals(2, stateWithMulti.configuredMultiCount)

        // Expired temporary session cookie revokes readiness until re-pasted
        val expiredMulti1 = multi1Ready.copy(prSessionExpired = true)
        val expiredState = stateWithMulti.copy(
            slotStatuses = mapOf(
                BrowserSlot.MULTI_1 to expiredMulti1,
                BrowserSlot.MULTI_2 to multi2Incomplete,
            ),
        )
        assertFalse(expiredMulti1.isReady)
        assertFalse(expiredState.canUnlockBrowser)
    }
}
