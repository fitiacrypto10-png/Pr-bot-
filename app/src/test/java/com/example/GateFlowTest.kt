package com.example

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

        val onlyTt = initial.copy(isTikTokConnected = true)
        assertFalse(onlyTt.canUnlockBrowser)

        val prAndTt = initial.copy(
            isPrSocialConnected = true,
            isTikTokConnected = true,
        )
        assertTrue(prAndTt.canUnlockBrowser)
        assertEquals(1, prAndTt.connectedSocialCount)
        assertEquals(2, prAndTt.connectedCount)

        val allThree = initial.copy(
            isPrSocialConnected = true,
            isInstagramConnected = true,
            isTikTokConnected = true,
        )
        assertTrue(allThree.canUnlockBrowser)
        assertEquals(2, allThree.connectedSocialCount)
        assertEquals(2, allThree.connectedCount)
    }
}
