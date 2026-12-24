package com.example

import android.webkit.WebView
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.BundledScripts
import com.example.browser.PrPauseAnalysisSummary
import com.example.browser.PrPauseEvent
import com.example.browser.RunnerPhase
import com.example.browser.WebViewAccessor
import com.example.domain.SiteTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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
    fun decodesPrStatsJsonWithBalanceAndCounters() {
        val raw = "\"{\\\"r\\\":\\\"ok\\\",\\\"balance\\\":0.30,\\\"verifying\\\":12,\\\"rejected\\\":2,\\\"gain\\\":0.045,\\\"count\\\":9,\\\"paid_total\\\":1.85}\""
        val obj = AutoTaskEngine.decodeJsJsonResult(raw)
        assertNotNull(obj)
        assertEquals("ok", obj?.optString("r"))
        assertEquals(0.30, obj?.optDouble("balance") ?: -1.0, 0.0001)
        assertEquals(12, obj?.optInt("verifying"))
        assertEquals(2, obj?.optInt("rejected"))
        assertEquals(0.045, obj?.optDouble("gain") ?: -1.0, 0.0001)
        assertEquals(9, obj?.optInt("count"))
        assertEquals(1.85, obj?.optDouble("paid_total") ?: -1.0, 0.0001)
        assertEquals("https://pr.social/my-tasks", AutoTaskEngine.PR_MY_TASKS_URL)
    }

    @Test
    fun decodesMyTasksStatsPayload() {
        val raw = "\"{\\\"r\\\":\\\"ok\\\",\\\"source\\\":\\\"my-tasks\\\",\\\"validated\\\":124,\\\"rejected\\\":3,\\\"verifying\\\":7,\\\"paid_total\\\":2.15}\""
        val obj = AutoTaskEngine.decodeJsJsonResult(raw)
        assertNotNull(obj)
        assertEquals("my-tasks", obj?.optString("source"))
        assertEquals(124, obj?.optInt("validated"))
        assertEquals(3, obj?.optInt("rejected"))
        assertEquals(7, obj?.optInt("verifying"))
        assertEquals(2.15, obj?.optDouble("paid_total") ?: -1.0, 0.0001)
    }

    @Test
    fun decodesLikeCoordinatesAndCancelResults() {
        val locRaw = "\"{\\\"r\\\":\\\"located\\\",\\\"rate\\\":false,\\\"cx\\\":180.5,\\\"cy\\\":420.0,\\\"vw\\\":360,\\\"vh\\\":800}\""
        val locObj = AutoTaskEngine.decodeJsJsonResult(locRaw)
        assertNotNull(locObj)
        assertEquals("located", locObj?.optString("r"))
        assertEquals(180.5, locObj?.optDouble("cx") ?: -1.0, 0.01)
        assertEquals(420.0, locObj?.optDouble("cy") ?: -1.0, 0.01)
        assertEquals(360.0, locObj?.optDouble("vw") ?: -1.0, 0.01)
        assertEquals(800.0, locObj?.optDouble("vh") ?: -1.0, 0.01)

        val cancelObj = AutoTaskEngine.decodeJsJsonResult("\"{\\\"r\\\":\\\"cancelled\\\"}\"")
        assertEquals("cancelled", cancelObj?.optString("r"))
    }

    @Test
    fun returnsNullOnEmptyOrNullLiteral() {
        assertNull(AutoTaskEngine.decodeJsJsonResult(null))
        assertNull(AutoTaskEngine.decodeJsJsonResult("null"))
        assertNull(AutoTaskEngine.decodeJsJsonResult(""))
    }

    @Test
    fun batchLimitAndCooldownConstantsMatchSpecification() {
        assertEquals(50, AutoTaskEngine.CYCLE_TOTAL_TASKS)
        assertEquals(25, AutoTaskEngine.CYCLE_MID_PAUSE_AT)
        assertEquals(300, AutoTaskEngine.MID_PAUSE_DURATION_SECONDS)
        assertEquals(25, AutoTaskEngine.BATCH_TASK_LIMIT)
        assertEquals(300, AutoTaskEngine.BATCH_COOLDOWN_SECONDS)
        assertEquals(300, AutoTaskEngine.WARMUP_DURATION_SECONDS)
        assertEquals(0, AutoTaskEngine.IDLE_REST_DURATION_SECONDS)
    }

    @Test
    fun formatCycleBadgeAndPauseAnalysisRoundTrip() {
        val freeState = AutoRunnerState(isRunning = true, cycleArmed = false, completedInSession = 14)
        assertEquals("Libre · 14", AutoTaskEngine.formatCycleBadge(freeState))

        val armedState = AutoRunnerState(isRunning = true, cycleArmed = true, cycleNumber = 1, completedInSession = 22)
        assertEquals("22/50", AutoTaskEngine.formatCycleBadge(armedState))

        val extendedState = AutoRunnerState(
            isRunning = true,
            cycleArmed = true,
            cycleNumber = 1,
            completedInSession = 54,
            waitingForPrPauseAfter50 = true,
        )
        assertEquals("54/50+", AutoTaskEngine.formatCycleBadge(extendedState))

        val restingState = AutoRunnerState(
            isRunning = true,
            phase = RunnerPhase.BATCH_COOLDOWN,
            batchRestRemainingSeconds = 299,
        )
        assertEquals("04:59", AutoTaskEngine.formatCycleBadge(restingState))

        val ev1 = PrPauseEvent(
            index = 1,
            timestampMs = 1_700_000_000_000L,
            tasksSinceLastPause = 42,
            totalSessionTasks = 42,
            todayCountAtPause = 42,
            lastHourCountAtPause = 38,
            elapsedSinceLastEventMinutes = 35,
            reportedDurationSeconds = 900,
            durationText = "15 min",
            durationSource = "badge",
            bufferedWaitSeconds = 1200,
            scope = "all",
            rawHint = "Une pause pour protéger vos comptes · 15 min",
            wasCycleArmed = false,
            cycleNumber = 0,
        )
        val ev2 = ev1.copy(
            index = 2,
            timestampMs = 1_700_003_600_000L,
            tasksSinceLastPause = 54,
            totalSessionTasks = 96,
            elapsedSinceLastEventMinutes = 60,
            wasCycleArmed = true,
            cycleNumber = 1,
        )
        val summary = PrPauseAnalysisSummary(
            events = listOf(ev1, ev2),
            maxTasksWithoutPause = 54,
            cyclesExtendedBeyond50 = 1,
            midPausesExecuted = 1,
            lastSessionStartMs = 1_699_998_000_000L,
        )
        val restored = PrPauseAnalysisSummary.fromJsonString(summary.toJsonString())
        assertEquals(2, restored.totalPauses)
        assertEquals(54, restored.maxTasksWithoutPause)
        assertEquals(1, restored.cyclesExtendedBeyond50)
        assertEquals(1, restored.midPausesExecuted)
        assertEquals(48.0, restored.averageTasksBeforePause!!, 0.01)
        assertEquals(15.0, restored.averageReportedPauseMinutes!!, 0.01)
        val report = restored.buildReportText()
        assertTrue(report.contains("RAPPORT D'ANALYSE PAUSE PR.SOCIAL"))
        assertTrue(report.contains("48.0"))
        assertTrue(report.contains("Une pause pour protéger vos comptes"))
    }

    @Test
    fun calculateFirstCycleTargetAdaptsToTodayPreExistingTasks() {
        // Explicit 50-task batch helper checks
        assertEquals(20, AutoTaskEngine.calculateFirstCycleTarget(30, 50))
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTarget(0, 50))
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTarget(-5, 50))
        assertEquals(2, AutoTaskEngine.calculateFirstCycleTarget(48, 50))
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTarget(50, 50))
        assertEquals(15, AutoTaskEngine.calculateFirstCycleTarget(85, 50))
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTarget(100, 50))
        // Default batchLimit is now 25 tasks
        assertEquals(25, AutoTaskEngine.calculateFirstCycleTarget(0))
    }

    @Test
    fun formatCountdownMmSsFormatsCorrectly() {
        assertEquals("15:00", AutoTaskEngine.formatCountdownMmSs(900))
        assertEquals("01:05", AutoTaskEngine.formatCountdownMmSs(65))
        assertEquals("00:00", AutoTaskEngine.formatCountdownMmSs(0))
        assertEquals("00:00", AutoTaskEngine.formatCountdownMmSs(-10))
    }

    @Test
    fun engineStaysRunningWhenWebViewsUnavailableUntilExplicitlyStopped() = runBlocking {
        val appContext = RuntimeEnvironment.getApplication()
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val engine = AutoTaskEngine(
                context = appContext,
                scope = testScope,
                log = { _, _, _, _ -> },
                onBlockedExternal = { _, _, _ -> },
                onToast = {},
            )
            engine.attachAccessor(
                object : WebViewAccessor {
                    override fun getWebView(site: SiteTarget): WebView? = null
                    override fun switchVisibleSite(site: SiteTarget) {}
                    override fun loadUrl(site: SiteTarget, url: String) {}
                }
            )

            engine.start()
            delay(2_200L)

            assertTrue("Engine must remain running until stop() is called", engine.state.value.isRunning)
            assertEquals(RunnerPhase.PAUSED, engine.state.value.phase)

            engine.stop()
            assertFalse("Engine must stop only when stop() is called", engine.state.value.isRunning)
            assertEquals(RunnerPhase.IDLE, engine.state.value.phase)
        } finally {
            testScope.cancel()
        }
    }

    @Test
    fun userPauseAndResumeKeepRunnerAliveAndClearOnStop() = runBlocking {
        val appContext = RuntimeEnvironment.getApplication()
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val engine = AutoTaskEngine(
                context = appContext,
                scope = testScope,
                log = { _, _, _, _ -> },
                onBlockedExternal = { _, _, _ -> },
                onToast = {},
            )
            engine.attachAccessor(
                object : WebViewAccessor {
                    override fun getWebView(site: SiteTarget): WebView? = null
                    override fun switchVisibleSite(site: SiteTarget) {}
                    override fun loadUrl(site: SiteTarget, url: String) {}
                }
            )

            // Pause while stopped must be a no-op
            engine.togglePause()
            assertFalse(engine.state.value.isPaused)

            engine.start()
            delay(300L)
            assertTrue(engine.state.value.isRunning)
            assertFalse(engine.state.value.isPaused)

            engine.togglePause()
            assertTrue(engine.state.value.isRunning)
            assertTrue(engine.state.value.isPaused)
            assertEquals(RunnerPhase.PAUSED, engine.state.value.phase)

            engine.togglePause()
            assertTrue(engine.state.value.isRunning)
            assertFalse(engine.state.value.isPaused)

            engine.pause()
            assertTrue(engine.state.value.isPaused)
            engine.stop()
            assertFalse(engine.state.value.isRunning)
            assertFalse(engine.state.value.isPaused)
            assertEquals(RunnerPhase.IDLE, engine.state.value.phase)
        } finally {
            testScope.cancel()
        }
    }

    @Test
    fun allFifteenBundledScriptsAreActiveLoadableAndClean() {
        val appContext = RuntimeEnvironment.getApplication()
        assertEquals(15, BundledScripts.all.size)
        for (meta in BundledScripts.all) {
            assertTrue("${meta.filename} should be active by default", meta.enabledInQuickBar)
            val src = BundledScripts.loadSource(appContext, meta.filename)
            assertTrue("${meta.filename} should not be blank", src.isNotBlank())
            val hasArabicTypo = src.any { it in '\u0600'..'\u06FF' }
            assertFalse("${meta.filename} must not contain stray Arabic characters", hasArabicTypo)
        }
    }

    @Test
    fun decodesPendingVerifyAndObstacleDiagnosticsPayloads() {
        val pendingObj = AutoTaskEngine.decodeJsJsonResult("\"{\\\"r\\\":\\\"pending_verify\\\",\\\"k\\\":\\\"like\\\"}\"")
        assertNotNull(pendingObj)
        assertEquals("pending_verify", pendingObj?.optString("r"))
        assertEquals("like", pendingObj?.optString("k"))

        val obstacleObj = AutoTaskEngine.decodeJsJsonResult(
            "\"{\\\"r\\\":\\\"still_pending\\\",\\\"obstacle\\\":\\\"not_done\\\",\\\"hasCheck\\\":true,\\\"hasContinue\\\":true,\\\"hint\\\":\\\"Abonnez-vous d'abord\\\"}\""
        )
        assertNotNull(obstacleObj)
        assertEquals("still_pending", obstacleObj?.optString("r"))
        assertEquals("not_done", obstacleObj?.optString("obstacle"))
        assertTrue(obstacleObj?.optBoolean("hasCheck") == true)
        assertTrue(obstacleObj?.optBoolean("hasContinue") == true)
    }

    @Test
    fun computeAntiBanPauseSecondsMatchesSafetyBufferExamples() {
        assertEquals(120, AutoTaskEngine.computeAntiBanPauseSeconds(60))   // 1 min -> 2 min
        assertEquals(180, AutoTaskEngine.computeAntiBanPauseSeconds(120))  // 2 min -> 3 min
        assertEquals(240, AutoTaskEngine.computeAntiBanPauseSeconds(180))  // 3 min -> 4 min
        assertEquals(420, AutoTaskEngine.computeAntiBanPauseSeconds(300))  // 5 min -> 7 min
        assertEquals(540, AutoTaskEngine.computeAntiBanPauseSeconds(420))  // 7 min -> 9 min
        assertEquals(780, AutoTaskEngine.computeAntiBanPauseSeconds(600))  // 10 min -> 13 min
        assertEquals(1200, AutoTaskEngine.computeAntiBanPauseSeconds(900)) // 15 min -> 20 min
        assertEquals(120, AutoTaskEngine.computeAntiBanPauseSeconds(30))   // <1 min -> 2 min min safety
        assertEquals(AutoTaskEngine.MAX_ANTI_BAN_PAUSE_SECONDS, AutoTaskEngine.computeAntiBanPauseSeconds(99_999))
    }

    @Test
    fun decodesPrPausePayload() {
        val raw = "\"{\\\"r\\\":\\\"pr_pause\\\",\\\"pauseSeconds\\\":120,\\\"scope\\\":\\\"follow\\\",\\\"durationSource\\\":\\\"badge\\\",\\\"durationText\\\":\\\"2 min\\\",\\\"hint\\\":\\\"Limite horaire atteinte: 50.\\\"}\""
        val obj = AutoTaskEngine.decodeJsJsonResult(raw)
        assertNotNull(obj)
        assertEquals("pr_pause", obj?.optString("r"))
        assertEquals(120, obj?.optInt("pauseSeconds"))
        assertEquals("follow", obj?.optString("scope"))
        assertEquals("badge", obj?.optString("durationSource"))
        assertEquals("2 min", obj?.optString("durationText"))
    }

    @Test
    fun countTasksInLastHourAndCycleTargetMatchRollingHourLimit() {
        assertEquals(5, AutoTaskEngine.MAX_MY_TASKS_SCAN_PAGES)
        assertEquals("https://pr.social/dashboard", AutoTaskEngine.PR_DASHBOARD_URL)

        val ages = listOf(0, 6, 6, 12, 25, 45, 59, 60, 75, 120)
        assertEquals(7, AutoTaskEngine.countTasksInLastHour(ages))
        assertEquals(0, AutoTaskEngine.countTasksInLastHour(listOf(60, 90, 1440)))
        assertEquals(0, AutoTaskEngine.countTasksInLastHour(emptyList()))

        // 33 tasks done in the last hour -> 17 remaining before PR.SOCIAL 50/h limit
        assertEquals(17, AutoTaskEngine.calculateFirstCycleTargetFromHour(33, 50))
        // 0 tasks in last hour (default 50-task cycle) -> full 50-task cycle
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTargetFromHour(0))
        // 50+ tasks saturated at 5-page cap -> full cycle (PR.SOCIAL handles pause banner if active)
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTargetFromHour(50, 50))
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTargetFromHour(55))
    }

    @Test
    fun decodesMyTasksPaginationAgesAndDashboardPayload() {
        val myTasksRaw = "\"{\\\"r\\\":\\\"ok\\\",\\\"source\\\":\\\"my-tasks\\\",\\\"in_progress\\\":0,\\\"verifying\\\":48,\\\"rejected\\\":1,\\\"validated\\\":678,\\\"page_from\\\":1,\\\"page_to\\\":10,\\\"page_total\\\":727,\\\"page_sig\\\":\\\"1-10/727\\\",\\\"has_next\\\":true,\\\"task_ages_min\\\":[6,6,7,7,7,8]}\""
        val mtObj = AutoTaskEngine.decodeJsJsonResult(myTasksRaw)
        assertNotNull(mtObj)
        assertEquals(0, mtObj?.optInt("in_progress"))
        assertEquals(48, mtObj?.optInt("verifying"))
        assertEquals(1, mtObj?.optInt("rejected"))
        assertEquals(678, mtObj?.optInt("validated"))
        assertEquals("1-10/727", mtObj?.optString("page_sig"))
        assertTrue(mtObj?.optBoolean("has_next") == true)
        assertEquals(6, mtObj?.optJSONArray("task_ages_min")?.length())

        val dashRaw = "\"{\\\"r\\\":\\\"ok\\\",\\\"source\\\":\\\"dashboard\\\",\\\"balance\\\":0.3144,\\\"count\\\":478,\\\"gain\\\":0.93,\\\"verifying\\\":48,\\\"paid_total\\\":1.0}\""
        val dObj = AutoTaskEngine.decodeJsJsonResult(dashRaw)
        assertNotNull(dObj)
        assertEquals("dashboard", dObj?.optString("source"))
        assertEquals(478, dObj?.optInt("count"))
        assertEquals(48, dObj?.optInt("verifying"))
        assertFalse("Dashboard payload must not confuse todayCount with Payée validated", dObj?.has("validated") == true)
    }
}

