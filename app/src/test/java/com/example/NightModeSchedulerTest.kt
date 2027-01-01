package com.example

import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.NightModeScheduler
import com.example.browser.NightModeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class NightModeSchedulerTest {

    private fun cal(year: Int, month: Int, day: Int, hour: Int, minute: Int): Calendar =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }

    @Test
    fun staysDisabledWhenToggleIsOff() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 25, 23, 0),
            featureEnabled = false,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = false,
            isNightCurrentlyRunning = false,
            activatedNightKey = "",
            manuallyStoppedNightKey = "",
        )
        assertEquals(NightModeStatus.DISABLED, decision.status)
        assertFalse(decision.shouldBeNightActive)
        assertFalse(decision.shouldAutoStart)
    }

    @Test
    fun preWindowAt22hWaitsUntil23hExactStart() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 25, 22, 15),
            featureEnabled = true,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = false,
            isNightCurrentlyRunning = false,
            activatedNightKey = "",
            manuallyStoppedNightKey = "",
        )
        assertEquals("2026-12-25", decision.nightKey)
        assertEquals(NightModeStatus.PRE_WINDOW_WAITING, decision.status)
        assertTrue(decision.shouldMarkOnlineWindow)
        assertFalse(decision.shouldBeNightActive)
        assertFalse(decision.shouldAutoStart)
    }

    @Test
    fun activatesPromptlyAt23h00WhenOnline() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 25, 23, 0),
            featureEnabled = true,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = false,
            isNightCurrentlyRunning = false,
            activatedNightKey = "",
            manuallyStoppedNightKey = "",
        )
        assertEquals("2026-12-25", decision.nightKey)
        assertEquals(NightModeStatus.ACTIVE, decision.status)
        assertTrue(decision.shouldBeNightActive)
        assertTrue(decision.shouldAutoStart)
        assertEquals("2026-12-25", decision.newActivatedNightKey)
    }

    @Test
    fun activatesIfOnlineBefore01h00Cutoff() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 26, 0, 45),
            featureEnabled = true,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = false,
            isNightCurrentlyRunning = false,
            activatedNightKey = "",
            manuallyStoppedNightKey = "",
        )
        assertEquals("2026-12-25", decision.nightKey)
        assertEquals(NightModeStatus.ACTIVE, decision.status)
        assertTrue(decision.shouldBeNightActive)
        assertTrue(decision.shouldAutoStart)
        assertEquals("2026-12-25", decision.newActivatedNightKey)
    }

    @Test
    fun staysOffAt04h00WhenPhoneWasOfflineDuring23hTo01hWindow() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 26, 4, 0),
            featureEnabled = true,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = false,
            isNightCurrentlyRunning = false,
            activatedNightKey = "",
            manuallyStoppedNightKey = "",
        )
        assertEquals("2026-12-25", decision.nightKey)
        assertEquals(NightModeStatus.MISSED_WINDOW, decision.status)
        assertFalse(decision.shouldBeNightActive)
        assertFalse(decision.shouldAutoStart)
        assertEquals("", decision.newActivatedNightKey)
    }

    @Test
    fun staysActiveAt04h00IfActivatedBefore01h00() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 26, 4, 0),
            featureEnabled = true,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = true,
            isNightCurrentlyRunning = true,
            activatedNightKey = "2026-12-25",
            manuallyStoppedNightKey = "",
        )
        assertEquals(NightModeStatus.ACTIVE, decision.status)
        assertTrue(decision.shouldBeNightActive)
        assertFalse(decision.shouldAutoStart)
        assertFalse(decision.shouldStopForMorning)
    }

    @Test
    fun stopsCleanlyAt06h00WhenPreviouslyActive() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 26, 6, 0),
            featureEnabled = true,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = true,
            isNightCurrentlyRunning = true,
            activatedNightKey = "2026-12-25",
            manuallyStoppedNightKey = "",
        )
        assertNull(decision.nightKey)
        assertEquals(NightModeStatus.ARMED_WAITING, decision.status)
        assertTrue(decision.shouldStopForMorning)
        assertFalse(decision.shouldBeNightActive)
    }

    @Test
    fun respectsManualStopForRemainderOfNightAndFormats20TaskBadge() {
        val decision = NightModeScheduler.evaluate(
            now = cal(2026, 12, 26, 1, 30),
            featureEnabled = true,
            isOnline = true,
            canRunAccounts = true,
            isRunnerRunning = false,
            isNightCurrentlyRunning = false,
            activatedNightKey = "2026-12-25",
            manuallyStoppedNightKey = "2026-12-25",
        )
        assertEquals(NightModeStatus.STOPPED_FOR_TONIGHT, decision.status)
        assertFalse(decision.shouldBeNightActive)
        assertFalse(decision.shouldAutoStart)

        assertEquals(20, AutoTaskEngine.NIGHT_CYCLE_TOTAL_TASKS)
        assertEquals(11 * 60, AutoTaskEngine.NIGHT_BATCH_COOLDOWN_SECONDS)
        val nightBadge = AutoTaskEngine.formatCycleBadge(
            AutoRunnerState(
                completedInSession = 7,
                maxTasksPerSession = AutoTaskEngine.NIGHT_CYCLE_TOTAL_TASKS,
                isNightModeActive = true,
            )
        )
        assertEquals("7/20", nightBadge)
    }
}
