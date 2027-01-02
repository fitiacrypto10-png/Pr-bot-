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
        assertEquals(45, AutoTaskEngine.CYCLE_TOTAL_TASKS)
        assertEquals(45, AutoTaskEngine.CYCLE_MID_PAUSE_AT)
        assertEquals(1500, AutoTaskEngine.MID_PAUSE_DURATION_SECONDS)
        assertEquals(45, AutoTaskEngine.BATCH_TASK_LIMIT)
        assertEquals(1500, AutoTaskEngine.BATCH_COOLDOWN_SECONDS)
        assertEquals(480, AutoTaskEngine.WARMUP_DURATION_SECONDS)
        assertEquals(1020, AutoTaskEngine.IDLE_REST_DURATION_SECONDS)
    }

    @Test
    fun formatCycleBadgeAndPauseAnalysisRoundTrip() {
        val freeState = AutoRunnerState(isRunning = true, cycleArmed = false, completedInSession = 14)
        assertEquals("Libre · 14", AutoTaskEngine.formatCycleBadge(freeState))

        val armedState = AutoRunnerState(isRunning = true, cycleArmed = true, cycleNumber = 1, completedInSession = 22)
        assertEquals("22/45", AutoTaskEngine.formatCycleBadge(armedState))

        val extendedState = AutoRunnerState(
            isRunning = true,
            cycleArmed = true,
            cycleNumber = 1,
            completedInSession = 48,
            waitingForPrPauseAfter50 = true,
        )
        assertEquals("48/45+", AutoTaskEngine.formatCycleBadge(extendedState))

        val restingState = AutoRunnerState(
            isRunning = true,
            phase = RunnerPhase.BATCH_COOLDOWN,
            batchRestRemainingSeconds = 1499,
        )
        assertEquals("24:59", AutoTaskEngine.formatCycleBadge(restingState))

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
        // Default batchLimit is now 45 tasks
        assertEquals(45, AutoTaskEngine.calculateFirstCycleTarget(0))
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
    fun allBundledScriptsAreActiveLoadableAndClean() {
        val appContext = RuntimeEnvironment.getApplication()
        assertEquals(20, BundledScripts.all.size)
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
        // 0 tasks in last hour (default 45-task cycle) -> full 45-task cycle
        assertEquals(45, AutoTaskEngine.calculateFirstCycleTargetFromHour(0))
        // 50+ tasks saturated at 5-page cap -> full cycle (PR.SOCIAL handles pause banner if active)
        assertEquals(50, AutoTaskEngine.calculateFirstCycleTargetFromHour(50, 50))
        assertEquals(45, AutoTaskEngine.calculateFirstCycleTargetFromHour(55))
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

    @Test
    fun pauseAnalyzerDetectsRollingWindowAndObservedHourlyRate() {
        val baseMs = 1_766_568_540_000L // arbitrary stable epoch
        val events = listOf(
            PrPauseEvent(
                index = 1,
                timestampMs = baseMs,
                tasksSinceLastPause = 6,
                totalSessionTasks = 6,
                todayCountAtPause = 107,
                lastHourCountAtPause = 50,
                elapsedSinceLastEventMinutes = 2,
                reportedDurationSeconds = 540,
                durationText = "09:00",
                durationSource = "hint",
                bufferedWaitSeconds = 720,
                scope = "follow",
                rawHint = "Limite horaire atteinte: 50. 9 min",
                wasCycleArmed = false,
                cycleNumber = 0,
            ),
            PrPauseEvent(
                index = 2,
                timestampMs = baseMs + 57 * 60_000L,
                tasksSinceLastPause = 53,
                totalSessionTasks = 59,
                todayCountAtPause = 165,
                lastHourCountAtPause = 53,
                elapsedSinceLastEventMinutes = 44,
                reportedDurationSeconds = 60,
                durationText = "01:00",
                durationSource = "hint",
                bufferedWaitSeconds = 120,
                scope = "follow",
                rawHint = "Limite horaire atteinte: 50. 1 min",
                wasCycleArmed = true,
                cycleNumber = 1,
            ),
            PrPauseEvent(
                index = 3,
                timestampMs = baseMs + 191 * 60_000L,
                tasksSinceLastPause = 3,
                totalSessionTasks = 165,
                todayCountAtPause = 272,
                lastHourCountAtPause = 50,
                elapsedSinceLastEventMinutes = 0,
                reportedDurationSeconds = 53,
                durationText = "00:53",
                durationSource = "hint",
                bufferedWaitSeconds = 120,
                scope = "follow",
                rawHint = "Limite horaire atteinte: 50. 53 s",
                wasCycleArmed = true,
                cycleNumber = 1,
            ),
        )
        val summary = PrPauseAnalysisSummary(
            events = events,
            maxTasksWithoutPause = 53,
            cyclesExtendedBeyond50 = 1,
            midPausesExecuted = 2,
            lastSessionStartMs = baseMs - 2 * 60_000L,
        )

        assertEquals(2, summary.microPauseCount)
        val rate = summary.observedTasksPerHour
        assertNotNull(rate)
        // (272 - 107) = 165 tasks over 191 min (~3.183 h) => ~51.8 tasks/h
        assertTrue("Expected ~51.8 t./h but got $rate", rate!! in 51.0..52.6)
        assertTrue(
            "Diagnostic should recognize rolling 50/60 min window",
            summary.diagnosticLine().contains("Limite glissante 50/60 min confirmée"),
        )
        val report = summary.buildReportText()
        assertTrue(report.contains("micro-pauses ≤ 2 min"))
        assertTrue(report.contains("Débit réel observé"))
    }

    @Test
    fun autoSelectSecondaryPrPauseReturnIncludesDurationMetadata() {
        val scriptFile = java.io.File("src/main/assets/scripts/auto_select.js")
        val resolved = if (scriptFile.exists()) scriptFile else java.io.File("app/src/main/assets/scripts/auto_select.js")
        assertTrue("auto_select.js must exist", resolved.exists())
        val src = resolved.readText()
        val matches = Regex("""if \(prPause\) \{[\s\S]*?return JSON\.stringify\(\{[\s\S]*?\}\);""").findAll(src).toList()
        assertTrue("Expected at least 2 prPause return blocks, found ${matches.size}", matches.size >= 2)
        matches.forEachIndexed { idx, match ->
            val block = match.value
            assertTrue("prPause block #$idx must include durationSource", block.contains("durationSource: prPause.durationSource"))
            assertTrue("prPause block #$idx must include durationText", block.contains("durationText: prPause.durationText"))
            assertTrue("prPause block #$idx must include platform", block.contains("platform: prPause.platform"))
        }
        assertTrue(src.contains("function isOtherPlatformText("))
        assertTrue(src.contains("function isInstagramText("))
    }

    @Test
    fun filtersOutNonInstagramAndGenericPauseBannersKeepingOnlyInstagram() {
        // Non-Instagram platforms (including 10h Twitter/X, YouTube, TikTok, VK) MUST be ignored
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · X · Limite journalière atteinte · 10 h"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · X · Limite journalière atteinte · 12 h"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes Abonnements · X Limite horaire atteinte: 12 h"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes sur X · 2 h 8 min"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · Twitter · 10 h"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · TikTok · 1 h 36 min"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · YouTube · 45 min"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · Snapchat · 30 min"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · VK · 1 h"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Pause 𝕏 · 10 h"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Pause", platform = "other"))
        // Mixed banner naming both Twitter/X and Instagram MUST be ignored safely
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Pause Twitter & Instagram · 10 h", platform = "instagram"))

        // Generic/unidentified banners (no Instagram label or icon verified) MUST be ignored in "Tous"
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · Limite horaire atteinte: 50. 5 min"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · 10x plus vite"))
        assertTrue(AutoTaskEngine.isNonInstagramPauseHint("", platform = "generic"))

        // Strictly verified Instagram banners MUST be kept
        assertFalse(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes Abonnements · Instagram Limite horaire atteinte: 50. 6 min"))
        assertFalse(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · Instagram · 15 min", platform = "instagram"))
        assertFalse(AutoTaskEngine.isNonInstagramPauseHint("Une pause pour protéger vos comptes · Limite horaire atteinte: 50. 6 min", platform = "instagram"))

        val f = java.io.File("src/main/assets/scripts/auto_select.js")
        val selectJs = (if (f.exists()) f else java.io.File("app/src/main/assets/scripts/auto_select.js")).readText()
        assertTrue("detectPrPauseBanner must inspect element markers/icons", selectJs.contains("var cardMarkers = collectElementMarkers(card);"))
        assertTrue("detectPrPauseBanner must check Instagram gradient icon", selectJs.contains("hasInstagramGradientIcon(card)"))
        assertTrue("detectPrPauseBanner must never fall back to genericMatchResult", !selectJs.contains("genericMatchResult"))
        assertTrue("detectPrPauseBanner must strictly skip unverified or non-target banners", selectJs.contains("if (!bannerPlatform) continue;") && selectJs.contains("if (wantedPlatform && bannerPlatform !== wantedPlatform) continue;"))
    }

    @Test
    fun autoSelectHandlesEnglishTopRewardSortWithoutLooping() {
        val scriptFile = java.io.File("src/main/assets/scripts/auto_select.js")
        val resolved = if (scriptFile.exists()) scriptFile else java.io.File("app/src/main/assets/scripts/auto_select.js")
        assertTrue("auto_select.js must exist", resolved.exists())
        val src = resolved.readText()
        assertTrue("Must recognize English 'Top reward' sort option", src.contains("Top reward") && src.contains("top reward"))
        assertTrue("Must guard against re-clicking open 'Sort by' sheet", src.contains("openSortSheet"))
        assertTrue("Must cap sort attempts per load", src.contains("__pbSortAttempts <= 2"))
    }

    @Test
    fun allPrSocialScriptsSupportBothFrenchAndEnglish() {
        fun readScript(name: String): String {
            val f = java.io.File("src/main/assets/scripts/$name")
            val resolved = if (f.exists()) f else java.io.File("app/src/main/assets/scripts/$name")
            assertTrue("$name must exist", resolved.exists())
            return resolved.readText()
        }

        val select = readScript("auto_select.js")
        assertTrue(select.contains("Continuer|Continue"))
        assertTrue(select.contains("V[ée]rifier|Verify"))
        assertTrue(select.contains("Keep task"))
        assertTrue(select.contains("Top reward"))

        val panel = readScript("auto_panel.js")
        assertTrue(panel.contains("Continuer|Continue"))
        assertTrue(panel.contains("V[ée]rifier|Verify"))
        assertTrue(panel.contains("Start task"))

        val verify = readScript("auto_verify.js")
        assertTrue(verify.contains("Continuer|Continue"))
        assertTrue(verify.contains("Verify\\s+in"))
        assertTrue(verify.contains("Got it"))

        val stats = readScript("auto_stats.js")
        assertTrue(stats.contains("On review"))
        assertTrue(stats.contains("In review"))
        assertTrue(stats.contains("En v[ée]rification"))
    }

    @Test
    fun cancelsOnlyOnRestrictedAgeGatedBrokenProfilesOrExpiredTasks() {
        fun readFile(relPath: String): String {
            val f = java.io.File(relPath)
            val resolved = if (f.exists()) f else java.io.File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        for (script in listOf("auto_ig_follow.js", "ig_like.js")) {
            val src = readFile("src/main/assets/scripts/$script")
            assertTrue("$script must detect age-restricted/restricted profiles", src.contains("ageRestricted"))
            assertTrue("$script must return reason: 'restricted'", src.contains("reason: 'restricted'"))
            assertTrue("$script must match FR age restriction", src.contains("profil\\s+restreint") && src.contains("vous\\s+devez\\s+avoir"))
            assertTrue("$script must match EN age restriction", src.contains("restricted\\s+profile") && src.contains("you\\s+must\\s+be"))
        }

        val panel = readFile("src/main/assets/scripts/auto_panel.js")
        val cancelOccurrences = Regex("""Cancel task""").findAll(panel).count()
        assertEquals("auto_panel.js must only reference Cancel task inside __pbForceCancel", 1, cancelOccurrences)
        assertTrue(panel.contains("var cancelForce = find(/Annuler la t[âa]che|Cancel task/i);"))

        val engine = readFile("src/main/java/com/example/browser/AutoTaskEngine.kt")
        val callCount = Regex("""cancelCurrentPrTask\(prView\)""").findAll(engine).count()
        assertEquals("AutoTaskEngine must centralize cancelCurrentPrTask calls across IG/TT/expired", 4, callCount)
        assertTrue(engine.contains("Profil Instagram restreint / limite d'âge — tâche annulée sur PR.SOCIAL."))
    }

    @Test
    fun strictInstagramOnlyFilteringAcrossAllPrScripts() {
        fun readFile(relPath: String): String {
            val f = java.io.File(relPath)
            val resolved = if (f.exists()) f else java.io.File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        val select = readFile("src/main/assets/scripts/auto_select.js")
        assertTrue("auto_select must detect card platform icon/markers directly in Tous", select.contains("function detectCardPlatform(card, fallbackBtn)"))
        assertTrue("auto_select must stay on the Tous tab without calling trySelectInstagramTab()", !select.contains("if (trySelectInstagramTab())"))
        assertTrue("auto_select must check open task panel heading", select.contains("function findOpenTaskPanel()"))
        assertTrue("auto_select must reject LinkedIn/TikTok/locked/screenshot tasks", select.contains("Linked\\s*In") && select.contains("Tik\\s*Tok") && select.contains("screenshotTaskRe") && select.contains("lockedHighRewardRe"))
        assertTrue("auto_select must filter Continuer buttons to active targetPlatform only", select.contains("cPlatform !== targetPlatform || screenshotTaskRe.test(cCardText)"))
        assertTrue("auto_select must support inner container scroll for end-of-list refresh", select.contains("didInnerScroll"))

        val panel = readFile("src/main/assets/scripts/auto_panel.js")
        assertTrue("auto_panel must never fall back to document.body.innerText", !panel.contains("document.body ? document.body.innerText"))
        assertTrue("auto_panel must isolate task heading before matching Instagram", panel.contains("function getPanelHeadingText("))
        assertTrue("auto_panel must require Instagram Follow or Like", panel.contains("(!isFollow && !isLike)"))
        assertTrue("auto_panel must block screenshot tasks", panel.contains("isScreenshot"))

        val start = readFile("src/main/assets/scripts/auto_start.js")
        assertTrue("auto_start must verify Instagram heading before clicking Commencer", start.contains("non_instagram") && start.contains("igTaskTitleRe"))

        val link = readFile("src/main/assets/scripts/auto_link.js")
        assertTrue("auto_link must never fall back to document-wide Instagram links", !link.contains("searchScope(document)"))
        assertTrue("auto_link must block non-Instagram/screenshot modals", link.contains("wrongNetwork: true"))
        assertTrue(
            "auto_link must only click Next task on verified target-platform spots-taken/expired sheets",
            link.contains("targetTaskTitleRe.test(modalHeading) && (spotsTakenRe.test(modal) || expiredInModal)")
        )

        val verify = readFile("src/main/assets/scripts/auto_verify.js")
        assertTrue("auto_verify must never fall back to document.body inside panelTextFor", verify.contains("return '';"))
        assertTrue("auto_verify must guard check using taskHeading", verify.contains("otherNetworkRe.test(taskHeading)"))

        val engine = readFile("src/main/java/com/example/browser/AutoTaskEngine.kt")
        assertTrue("AutoTaskEngine must reset __pbIgTabTried on reload", engine.contains("window.__pbIgTabTried = 0;"))
        assertTrue("AutoTaskEngine must keep skipContinue alive until auto_select consumes it", !engine.contains("skipContinue = false\n                            continue"))
    }

    @Test
    fun blocksPrSocialOwnInstagramAccountAndGenericUrls() {
        assertTrue(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/prsocial.app"))
        assertTrue(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/prsocial.app/"))
        assertTrue(AutoTaskEngine.isBlockedTargetInstagramUrl("https://instagram.com/prsocial/?igsh=abc"))
        assertTrue(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/_u/prsocial.app/"))
        assertTrue(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/accounts/login/"))
        assertTrue(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/reel/"))
        assertTrue(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/"))

        assertFalse(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/anna.szubierajska"))
        assertFalse(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/chilwithies/"))
        assertFalse(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/_u/anna.szubierajska/"))
        assertFalse(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/p/C12345abc/"))
        assertFalse(AutoTaskEngine.isBlockedTargetInstagramUrl("https://www.instagram.com/reel/D98765xyz/"))

        val f = java.io.File("src/main/assets/scripts/auto_link.js")
        val link = (if (f.exists()) f else java.io.File("app/src/main/assets/scripts/auto_link.js")).readText()
        assertTrue("auto_link must block prsocial.app handle", link.contains("isOwnPrSocialHandle"))
        assertTrue("auto_link must wait when task link is not revealed yet", link.contains("pendingStartLinkRe"))
        assertTrue("auto_link must check handle matching on follow tasks", link.contains("extractTaskHandles"))
        assertTrue("auto_link must check vis() and inChromeNav() on all scanned elements", link.contains("if (!vis(e) || inChromeNav(e)) continue;"))
        assertTrue("auto_link must reject dialogs containing 4+ task prices", link.contains("dPrices && dPrices.length >= 4"))
        assertTrue("auto_link must prefer post/reel links on Like tasks", link.contains("if (postLink) return { link: postLink, mismatch: null };"))
        assertTrue("auto_link must recognize /username/p/ and /username/reel/ URLs as posts", link.contains("segs.length >= 2 && /^(?:p|reel|reels|tv)$/.test(segs[1])"))
    }

    @Test
    fun emptyTasksReloadIsBulletproofAcrossDevices() {
        val busted = AutoTaskEngine.buildTasksReloadUrl("https://pr.social/tasks", 123456L)
        assertEquals("https://pr.social/tasks?_r=123456", busted)
        assertTrue(com.example.domain.DomainWhitelist.validateUrl(busted).isAllowed)

        val bustedWithQuery = AutoTaskEngine.buildTasksReloadUrl("https://pr.social/tasks?tab=all#top", 99L)
        assertEquals("https://pr.social/tasks?tab=all&_r=99", bustedWithQuery)

        // Token already advanced -> never trigger fallback reload.
        assertFalse(AutoTaskEngine.shouldTriggerFallbackReload(tokenBefore = 5, tokenAfter = 6, waitedMs = 5_000, progress = 0))
        // Too early -> wait for primary reload.
        assertFalse(AutoTaskEngine.shouldTriggerFallbackReload(tokenBefore = 5, tokenAfter = 5, waitedMs = 1_500, progress = 0))
        // Stalled at 0% or stuck at 100% after threshold -> trigger fallback reload immediately.
        assertTrue(AutoTaskEngine.shouldTriggerFallbackReload(tokenBefore = 5, tokenAfter = 5, waitedMs = 3_500, progress = 0))
        assertTrue(AutoTaskEngine.shouldTriggerFallbackReload(tokenBefore = 5, tokenAfter = 5, waitedMs = 3_500, progress = 100))
        // Actively loading on a slow network -> give it more time until primary timeout.
        assertFalse(AutoTaskEngine.shouldTriggerFallbackReload(tokenBefore = 5, tokenAfter = 5, waitedMs = 3_500, progress = 55))
        assertTrue(AutoTaskEngine.shouldTriggerFallbackReload(tokenBefore = 5, tokenAfter = 5, waitedMs = 7_500, progress = 55))

        fun readFile(relPath: String): String {
            val f = java.io.File(relPath)
            val resolved = if (f.exists()) f else java.io.File("app/$relPath")
            assertTrue("$relPath must exist", resolved.exists())
            return resolved.readText()
        }

        val engine = readFile("src/main/java/com/example/browser/AutoTaskEngine.kt")
        assertTrue(
            "handleEmptyTasksReload must never return early after stats sync",
            !engine.contains("tasksSinceMyTasksSync = 0\n            return currentCoroutineContext().isActive"),
        )
        assertTrue("AutoTaskEngine must call reloadPrTasksPageWithFallback", engine.contains("reloadPrTasksPageWithFallback(acc, prView, attemptNumber = emptyReloadCount)"))
        assertTrue("AutoTaskEngine must cap consecutive scrolled ticks", engine.contains("consecutiveScrollOnlyCount >= MAX_CONSECUTIVE_SCROLL_TICKS"))
        assertTrue("AutoTaskEngine must cap consecutive next ticks", engine.contains("consecutiveNextPageCount >= MAX_CONSECUTIVE_NEXT_PAGE_TICKS"))
        assertTrue("AutoTaskEngine must force clearCache(false) only on fallback", engine.contains("webView.clearCache(false)"))

        val browser = readFile("src/main/java/com/example/ui/screens/BrowserScreen.kt")
        assertTrue("BrowserScreen must implement reloadBypassCache with NO_CACHE_HEADERS", browser.contains("override fun reloadBypassCache(") && browser.contains("AutoTaskEngine.NO_CACHE_HEADERS"))
        assertTrue("BrowserScreen must dispatch WebView loads on mainHandler", browser.contains("mainHandler.post {"))

        val select = readFile("src/main/assets/scripts/auto_select.js")
        assertTrue("auto_select must require > 5px inner scroll delta", select.contains("if (sEl.scrollTop > prevTop + 5)"))
    }

    @Test
    fun tiktokScriptsAreBundledAndNotDeletedBySync() {
        val ttFilenames = setOf("tt_follow.js", "tt_state.js", "tt_like.js", "tt_like_state.js", "tt_whoami.js")
        val bundledNames = BundledScripts.all.map { it.filename }.toSet()
        assertTrue("All 5 TikTok scripts must be bundled", bundledNames.containsAll(ttFilenames))

        val syncFile = java.io.File("src/main/java/com/example/browser/BundledScripts.kt")
        val resolved = if (syncFile.exists()) syncFile else java.io.File("app/src/main/java/com/example/browser/BundledScripts.kt")
        val src = resolved.readText()
        assertTrue("BundledScripts must not delete TIKTOK scripts", !src.contains("deleteByTarget"))
    }

    @Test
    fun tiktokFollowUsesThreeStageSensorsAndRedButtonDetection() {
        assertEquals(6_000L, AutoTaskEngine.TT_FOLLOW_STAGE2_WAIT_MIN_MS)
        assertEquals(8_000L, AutoTaskEngine.TT_FOLLOW_STAGE2_WAIT_MAX_MS)
        assertEquals(5_000L, AutoTaskEngine.TT_FOLLOW_STAGE3_PR_WATCH_MS)
        assertTrue(AutoTaskEngine.TT_FOLLOW_STAGE2_WAIT_MIN_MS + AutoTaskEngine.TT_FOLLOW_STAGE3_PR_WATCH_MS >= 11_000L)

        // Pure sensor decision helpers
        assertTrue(AutoTaskEngine.isTikTokFollowConfirmed(org.json.JSONObject("""{"r":"following","isRed":false}""")))
        assertTrue(AutoTaskEngine.isTikTokFollowConfirmed(org.json.JSONObject("""{"r":"requested","isRed":false}""")))
        assertFalse(AutoTaskEngine.isTikTokFollowConfirmed(org.json.JSONObject("""{"r":"following","isRed":true}""")))
        assertTrue(AutoTaskEngine.isTikTokFollowReverted(org.json.JSONObject("""{"r":"follow","isRed":true}""")))
        assertTrue(AutoTaskEngine.isTikTokFollowReverted(org.json.JSONObject("""{"r":"none","isRed":true}""")))
        assertFalse(AutoTaskEngine.isTikTokFollowReverted(org.json.JSONObject("""{"r":"following","isRed":false}""")))

        val readLocal: (String) -> String = { rel ->
            val f = java.io.File(rel)
            (if (f.exists()) f else java.io.File("app/$rel")).readText()
        }
        val ttStateJs = readLocal("src/main/assets/scripts/tt_state.js")
        assertTrue("tt_state.js must detect TikTok red Follow background", ttStateJs.contains("isRedFollowBackground"))
        assertTrue("tt_state.js must return isRed flag", ttStateJs.contains("isRed:"))

        val engineSrc = readLocal("src/main/java/com/example/browser/AutoTaskEngine.kt")
        assertTrue("Engine must contain Stage 1/2 TikTok follow method", engineSrc.contains("confirmTikTokFollowWith3StageCheck"))
        assertTrue("Engine must run Stage 3 5s watch on PR.SOCIAL", engineSrc.contains("Capteur 3/3"))
    }

    @Test
    fun desktopModeStartsForTikTokLikesAndFollowsPermanently() {
        assertTrue(AutoTaskEngine.shouldStartInDesktopMode("tiktok", "like"))
        assertTrue(AutoTaskEngine.shouldStartInDesktopMode("tiktok", "follow"))
        assertTrue(AutoTaskEngine.shouldStartInDesktopMode("tiktok", "comment"))
        assertFalse(AutoTaskEngine.shouldStartInDesktopMode("instagram", "like"))
        assertFalse(AutoTaskEngine.shouldStartInDesktopMode("instagram", "follow"))

        val readLocal: (String) -> String = { rel ->
            val f = java.io.File(rel)
            (if (f.exists()) f else java.io.File("app/$rel")).readText()
        }
        val ttLikeJs = readLocal("src/main/assets/scripts/tt_like.js")
        val ttFollowJs = readLocal("src/main/assets/scripts/tt_follow.js")
        assertTrue("tt_like.js must detect Open TikTok app wall", ttLikeJs.contains("open_app"))
        assertTrue("tt_follow.js must detect Open TikTok app wall", ttFollowJs.contains("open_app"))

        val engineSrc = readLocal("src/main/java/com/example/browser/AutoTaskEngine.kt")
        assertTrue("Engine must call setDesktopMode", engineSrc.contains("acc.setDesktopMode("))
        assertTrue("Engine must retry with desktopFallbackUsed = true", engineSrc.contains("desktopFallbackUsed = true"))

        val factorySrc = readLocal("src/main/java/com/example/browser/RestrictedWebViewFactory.kt")
        assertTrue("RestrictedWebViewFactory must provide applyDesktopMode", factorySrc.contains("fun applyDesktopMode("))
    }

    @Test
    fun instagramDatePauseBannerSwitchesImmediatelyToTikTokWhenConnected() {
        val screenshotBanner = "Les tâches Instagram sont en pause jusqu'au 4 janv., 08:25 : les abonnements envoyés depuis votre compte n'ont pas été effectués. Les autres réseaux fonctionnent comme d'habitude."
        assertFalse(
            "Screenshot Instagram pause banner must be recognized as Instagram pause",
            AutoTaskEngine.isPauseForOtherPlatform(screenshotBanner, platform = "instagram", targetPlatform = "instagram"),
        )
        assertTrue(
            "Screenshot Instagram pause banner must be ignored while executing TikTok tasks",
            AutoTaskEngine.isPauseForOtherPlatform(screenshotBanner, platform = "instagram", targetPlatform = "tiktok"),
        )

        val nowMs = 1_766_880_000_000L
        assertEquals(
            "tiktok",
            AutoTaskEngine.chooseActivePlatformOnPause(
                pausedPlatform = "instagram",
                igConnected = true,
                ttConnected = true,
                igPausedUntilMs = nowMs + 3_600_000L,
                ttPausedUntilMs = 0L,
                nowMs = nowMs,
            ),
        )
        assertEquals(
            "instagram",
            AutoTaskEngine.chooseActivePlatformOnPause(
                pausedPlatform = "tiktok",
                igConnected = true,
                ttConnected = true,
                igPausedUntilMs = 0L,
                ttPausedUntilMs = nowMs + 3_600_000L,
                nowMs = nowMs,
            ),
        )
        assertNull(
            AutoTaskEngine.chooseActivePlatformOnPause(
                pausedPlatform = "instagram",
                igConnected = true,
                ttConnected = false,
                igPausedUntilMs = nowMs + 3_600_000L,
                ttPausedUntilMs = 0L,
                nowMs = nowMs,
            ),
        )
        assertNull(
            AutoTaskEngine.chooseActivePlatformOnPause(
                pausedPlatform = "tiktok",
                igConnected = true,
                ttConnected = true,
                igPausedUntilMs = nowMs + 3_600_000L,
                ttPausedUntilMs = nowMs + 3_600_000L,
                nowMs = nowMs,
            ),
        )

        // TikTok target ignores YouTube/X/Instagram pauses and accepts TikTok pauses
        assertTrue(AutoTaskEngine.isPauseForOtherPlatform("Pause · YouTube · 45 min", platform = "other", targetPlatform = "tiktok"))
        assertTrue(AutoTaskEngine.isPauseForOtherPlatform("Pause · X · 10 h", platform = "other", targetPlatform = "tiktok"))
        assertTrue(AutoTaskEngine.isPauseForOtherPlatform("Pause · Instagram · 15 min", platform = "instagram", targetPlatform = "tiktok"))
        assertFalse(AutoTaskEngine.isPauseForOtherPlatform("Les tâches TikTok sont en pause · 20 min", platform = "tiktok", targetPlatform = "tiktok"))

        val f = java.io.File("src/main/assets/scripts/auto_select.js")
        val selectJs = (if (f.exists()) f else java.io.File("app/src/main/assets/scripts/auto_select.js")).readText()
        assertTrue("auto_select must parse French future date pauses like 'jusqu'au 4 janv., 08:25' or 'avant le 13'", selectJs.contains("parseFutureDatePause"))
        assertTrue("auto_select must stay on Tous tab and return otherAvailable", selectJs.contains("otherAvailable"))
    }

    @Test
    fun filtersBlockedAndAllowedTikTokUrlsProperly() {
        assertTrue(AutoTaskEngine.isBlockedTargetTikTokUrl(""))
        assertTrue(AutoTaskEngine.isBlockedTargetTikTokUrl("https://www.tiktok.com/"))
        assertTrue(AutoTaskEngine.isBlockedTargetTikTokUrl("https://www.tiktok.com/login"))
        assertTrue(AutoTaskEngine.isBlockedTargetTikTokUrl("https://www.tiktok.com/explore"))
        assertTrue(AutoTaskEngine.isBlockedTargetTikTokUrl("https://www.tiktok.com/foryou"))
        assertTrue(AutoTaskEngine.isBlockedTargetTikTokUrl("https://www.tiktok.com/live"))

        assertFalse(AutoTaskEngine.isBlockedTargetTikTokUrl("https://www.tiktok.com/@creator_name"))
        assertFalse(AutoTaskEngine.isBlockedTargetTikTokUrl("https://www.tiktok.com/@creator_name/video/7401234567890"))
        assertFalse(AutoTaskEngine.isBlockedTargetTikTokUrl("https://vm.tiktok.com/ZM123abc/"))
    }

    @Test
    fun silentTikTokSyncTriggersOnceAfter10MinIgPauseAndRuns3StageCheck() {
        val tenMinMs = AutoTaskEngine.TT_SYNC_AFTER_IG_PAUSE_MS
        assertEquals(10 * 60_000L, tenMinMs)

        // Must NOT trigger when Instagram is not paused or before 10 min elapsed
        assertFalse(AutoTaskEngine.shouldRunSilentTtSync(isIgPaused = false, igPauseElapsedMs = 0L, alreadyDone = false, attemptedThisSession = false))
        assertFalse(AutoTaskEngine.shouldRunSilentTtSync(isIgPaused = false, igPauseElapsedMs = tenMinMs + 60_000L, alreadyDone = false, attemptedThisSession = false))
        assertFalse(AutoTaskEngine.shouldRunSilentTtSync(isIgPaused = true, igPauseElapsedMs = tenMinMs - 1L, alreadyDone = false, attemptedThisSession = false))

        // Triggers once IG pause reaches 10 minutes
        assertTrue(AutoTaskEngine.shouldRunSilentTtSync(isIgPaused = true, igPauseElapsedMs = tenMinMs, alreadyDone = false, attemptedThisSession = false))
        assertTrue(AutoTaskEngine.shouldRunSilentTtSync(isIgPaused = true, igPauseElapsedMs = tenMinMs + 30_000L, alreadyDone = false, attemptedThisSession = false))

        // Never re-triggers if already done or already attempted this session
        assertFalse(AutoTaskEngine.shouldRunSilentTtSync(isIgPaused = true, igPauseElapsedMs = tenMinMs + 30_000L, alreadyDone = true, attemptedThisSession = false))
        assertFalse(AutoTaskEngine.shouldRunSilentTtSync(isIgPaused = true, igPauseElapsedMs = tenMinMs + 30_000L, alreadyDone = false, attemptedThisSession = true))

        assertTrue(AutoTaskEngine.isInternalSilentUrl("https://www.tiktok.com/@stand_btl"))
        assertTrue(AutoTaskEngine.isInternalSilentUrl("https://www.tiktok.com/@stand_btl?_r=1&_t=ZS-9CbS1ZPsL00"))
        assertTrue(AutoTaskEngine.isInternalSilentUrl("https://www.tiktok.com/@stand_btl?lang=fr"))
        assertFalse(AutoTaskEngine.isInternalSilentUrl("https://www.tiktok.com/@other_creator"))
        assertFalse(AutoTaskEngine.isInternalSilentUrl(""))

        val readLocal: (String) -> String = { rel ->
            val f = java.io.File(rel)
            (if (f.exists()) f else java.io.File("app/$rel")).readText()
        }
        val engineSrc = readLocal("src/main/java/com/example/browser/AutoTaskEngine.kt")
        assertTrue("performSilentTtSync must run Stage 3 5s PR.SOCIAL check", engineSrc.contains("TT_FOLLOW_STAGE3_PR_WATCH_MS"))
        val selectJs = readLocal("src/main/assets/scripts/auto_select.js")
        val linkJs = readLocal("src/main/assets/scripts/auto_link.js")
        assertTrue("auto_select.js must detect TikTok brand SVG icons", selectJs.contains("hasTikTokBrandIcon"))
        assertTrue("auto_select.js must expose otherContinuePlatform for active task recovery", selectJs.contains("otherContinuePlatform"))
        assertTrue("auto_link.js must report inprogress_alert early", linkJs.contains("inprogress_alert"))
    }

    @Test
    fun tiktokFollowCancelsAfter3FailedAttemptsAndOnCaptchaOnlyOnTikTok() {
        val readLocal: (String) -> String = { rel ->
            val f = java.io.File(rel)
            (if (f.exists()) f else java.io.File("app/$rel")).readText()
        }

        // All 4 TikTok action/state scripts must detect TikTok captcha / robot verification
        for (script in listOf("tt_follow.js", "tt_state.js", "tt_like.js", "tt_like_state.js")) {
            val src = readLocal("src/main/assets/scripts/$script")
            assertTrue("$script must define hasTikTokCaptcha", src.contains("function hasTikTokCaptcha()"))
            assertTrue("$script must return r: 'captcha'", src.contains("r: 'captcha'"))
        }

        // Instagram scripts must remain untouched by TikTok captcha cancellation
        for (igScript in listOf("auto_ig_follow.js", "ig_like.js")) {
            val igSrc = readLocal("src/main/assets/scripts/$igScript")
            assertFalse("$igScript must not contain TikTok captcha detection", igSrc.contains("hasTikTokCaptcha"))
        }

        val engineSrc = readLocal("src/main/java/com/example/browser/AutoTaskEngine.kt")
        assertEquals(3, AutoTaskEngine.TT_FOLLOW_MAX_ATTEMPTS)
        assertTrue("Engine must define cancelTikTokPrTask", engineSrc.contains("private suspend fun cancelTikTokPrTask("))
        assertTrue("Engine must pass cancelPrOnFail = true on TikTok task action", engineSrc.contains("cancelPrOnFail = true"))
        assertTrue(
            "Engine must cancel PR.SOCIAL task after 3 failed TikTok follow attempts",
            engineSrc.contains("Suivi TikTok échoué après \$TT_FOLLOW_MAX_ATTEMPTS tentatives"),
        )
        assertTrue(
            "Engine must cancel PR.SOCIAL task immediately when TikTok captcha appears",
            engineSrc.contains("Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche."),
        )
        assertTrue(
            "Engine Capteur 3/3 must also cancel on TikTok captcha",
            engineSrc.contains("Capteur 3/3 : captcha / vérification robot TikTok détecté — annulation de la tâche sur PR.SOCIAL."),
        )
    }

    @Test
    fun multiPlatformPauseCardIsolatesInstagramRowFromYoutube() {
        val scriptFile = java.io.File("src/main/assets/scripts/auto_select.js")
        val resolved = if (scriptFile.exists()) scriptFile else java.io.File("app/src/main/assets/scripts/auto_select.js")
        assertTrue("auto_select.js must exist", resolved.exists())
        val selectJs = resolved.readText()

        assertTrue(
            "detectPrPauseBanner must recognize daily limit wording ('Limite quotidienne atteinte')",
            selectJs.contains("quotidienne"),
        )
        assertTrue(
            "detectPrPauseBanner must stop climbing before crossing into another platform row",
            selectJs.contains("if (baseCount >= 1 && parCount > baseCount) break;"),
        )
        assertTrue(
            "detectPrPauseBanner must isolate the matching single-platform row inside a shared pause card",
            selectJs.contains("function extractPlatformRowFromMultiCard(") &&
                selectJs.contains("if (totalPlatforms > 1 && wantedPlatform)"),
        )
        assertTrue(
            "detectPrPauseBanner must prefer the smallest matching row that carries a duration",
            selectJs.contains("bestWithDuration"),
        )

        // Isolated Instagram row text (without YouTube) MUST be accepted by Kotlin guard
        assertFalse(
            AutoTaskEngine.isPauseForOtherPlatform(
                hint = "Abonnements · Instagram Limite horaire atteinte: 50. 14 min",
                platform = "instagram",
                targetPlatform = "instagram",
            ),
        )
        // Mixed hint (if YouTube leaked in) MUST still be rejected safely
        assertTrue(
            AutoTaskEngine.isPauseForOtherPlatform(
                hint = "Abonnements · Instagram 14 min Abonnements aux chaînes · YouTube 7 h 50 min",
                platform = "instagram",
                targetPlatform = "instagram",
            ),
        )
    }

    @Test
    fun autoSelectPreventsLagCollisionsAndStuckPaginationLoop() {
        val scriptFile = java.io.File("src/main/assets/scripts/auto_select.js")
        val resolved = if (scriptFile.exists()) scriptFile else java.io.File("app/src/main/assets/scripts/auto_select.js")
        assertTrue("auto_select.js must exist", resolved.exists())
        val selectJs = resolved.readText()

        assertTrue("auto_select must define fastText to avoid synchronous innerText thrashing", selectJs.contains("function fastText("))
        assertTrue("auto_select must define isDisabledBtn to skip disabled Suivant buttons", selectJs.contains("function isDisabledBtn("))
        assertTrue("auto_select must guard against unchanged page after clicking Suivant", selectJs.contains("window.__pbLastPageSig") && selectJs.contains("window.__pbNextClicks"))
        assertTrue("auto_select must skip redundant TikTok pause scan when disconnected", selectJs.contains("shouldScanOtherPause"))
        assertTrue("auto_select must avoid key collisions on PR.SOCIAL cards without handle/id/href", selectJs.contains("hasStrongId") && selectJs.contains("'slot' + i"))
        assertTrue("findTaskCard must stop on plural Abonnements/Commenter and multiple prices", selectJs.contains("Commenter") && selectJs.contains("priceMatches.length > 1"))
        assertEquals(4, AutoTaskEngine.MAX_CONSECUTIVE_NEXT_PAGE_TICKS)
    }
}

