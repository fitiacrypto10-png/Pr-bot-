package com.example

import com.example.ui.MainUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GateFlowTest {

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
    }
}
