package com.example

import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.HybridSlotBridge
import com.example.browser.MultiSlotIgScriptResult
import com.example.browser.MultiSlotTaskCoordinator
import com.example.browser.PrTaskItem
import com.example.browser.PythonApiClient
import com.example.browser.RunnerPhase
import com.example.browser.SlotCookieGateway
import com.example.data.BrowserSlot
import com.example.domain.SiteTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiSlotScriptPipelineTest {

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun multiSlotsUsePythonToFetchAndValidateAndScriptsForInstagramOnly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val rawIgHttpFollowCalls = AtomicInteger(0)
        val rawIgHttpLikeCalls = AtomicInteger(0)
        val stepOrder = CopyOnWriteArrayList<String>()
        val loggedMessages = CopyOnWriteArrayList<String>()

        val client = buildMockHttpClient { url, cookie ->
            when {
                url.contains("instagram.com/api/v1/accounts/current_user") -> {
                    val user = if (cookie.contains("ig_m1")) "multi_one" else "multi_two"
                    200 to """{"user": {"username": "$user"}, "status": "ok"}"""
                }
                url.contains("instagram.com/api/v1/friendships/create/") -> {
                    rawIgHttpFollowCalls.incrementAndGet()
                    200 to """{"status": "ok"}"""
                }
                url.contains("instagram.com/api/v1/web/likes/") -> {
                    rawIgHttpLikeCalls.incrementAndGet()
                    200 to """{"status": "ok"}"""
                }
                url.contains("pr.social/dashboard") -> {
                    200 to """<script id="cab-data" type="application/json">{"balance": 1.0, "summary": {"today_count": 3}}</script>"""
                }
                url.contains("pr.social/my-tasks") -> {
                    200 to """<script id="cab-data" type="application/json">{"balance": 1.0, "summary": {"approved": 8}}</script>"""
                }
                url.contains("/api/cabinet/tasks/701/start") -> {
                    stepOrder.add("start_701")
                    200 to """{"ok": true, "target_url": "https://www.instagram.com/target_m1/"}"""
                }
                url.contains("/api/cabinet/tasks/702/start") -> {
                    stepOrder.add("start_702")
                    200 to """{"ok": true, "target_url": "https://www.instagram.com/p/C/"}"""
                }
                url.contains("/api/cabinet/tasks/701/api-check") -> {
                    stepOrder.add("check_701")
                    200 to """{"ok": true, "message": "Validé"}"""
                }
                url.contains("/api/cabinet/tasks/702/api-check") -> {
                    stepOrder.add("check_702")
                    200 to """{"ok": true, "message": "Validé"}"""
                }
                url.contains("/api/cabinet/tasks") -> {
                    if (cookie.contains("pr_m1")) {
                        200 to """{"tasks": [{"id": "701", "type": "follow", "platform": "instagram", "target": "https://www.instagram.com/target_m1/", "reward": 0.004}]}"""
                    } else {
                        200 to """{"tasks": [{"id": "702", "type": "like", "platform": "instagram", "target": "https://www.instagram.com/p/C/", "reward": 0.003}]}"""
                    }
                }
                else -> 200 to """{"ok": true}"""
            }
        }

        val bridge = object : HybridSlotBridge {
            override fun isDomSyncActiveForSlot(slot: BrowserSlot): Boolean = false

            override fun useScriptDrivenIgForSlot(slot: BrowserSlot): Boolean = slot.isTemporary

            override suspend fun executeIgViaSlotScript(
                slot: BrowserSlot,
                targetUrl: String,
                kind: String,
                igCookie: String,
            ): MultiSlotIgScriptResult {
                stepOrder.add("script_${slot.id}_$kind")
                return MultiSlotIgScriptResult(
                    outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                    detail = "Script IG ($kind) OK sur $targetUrl",
                    updatedIgCookie = igCookie,
                )
            }

            override suspend fun syncTasksToDomCache(tasks: List<PrTaskItem>, triedIds: Set<String>) = Unit
            override suspend fun executeIgFallback(targetUrl: String, kind: String) =
                AutoTaskEngine.HybridIgFallbackOutcome.FAILED
            override suspend fun verifyPrFallback(targetUrl: String?, kind: String) = false
            override suspend fun runActiveDomWarmupStep(allowLike: Boolean): String? = null
            override fun onPauseDetected(
                slot: BrowserSlot,
                runnerState: AutoRunnerState,
                hint: String,
                rawSeconds: Int,
                bufferedSeconds: Int,
            ) = Unit
            override fun triggerValidationVibration() = Unit
        }

        val gateway = object : SlotCookieGateway {
            override fun getPrCookie(slot: BrowserSlot): String = when (slot) {
                BrowserSlot.MULTI_1 -> "laravel_session=pr_m1"
                BrowserSlot.MULTI_2 -> "laravel_session=pr_m2"
                BrowserSlot.PRINCIPAL -> ""
            }

            override fun getIgCookie(slot: BrowserSlot): String = when (slot) {
                BrowserSlot.MULTI_1 -> "sessionid=ig_m1; csrftoken=c1"
                BrowserSlot.MULTI_2 -> "sessionid=ig_m2; csrftoken=c2"
                BrowserSlot.PRINCIPAL -> ""
            }

            override fun onCookiesUpdated(slot: BrowserSlot, site: SiteTarget, updatedCookie: String) = Unit
            override fun onSessionExpired(slot: BrowserSlot, site: SiteTarget, reason: String) = Unit
        }

        val coordinator = MultiSlotTaskCoordinator(
            scope = backgroundScope,
            apiClient = PythonApiClient(client),
            cookieGateway = gateway,
            log = { _, _, _, msg -> loggedMessages.add(msg) },
            onToast = { _ -> },
            ioDispatcher = dispatcher,
            hybridBridge = bridge,
        )

        val started = coordinator.startSlots(listOf(BrowserSlot.MULTI_1, BrowserSlot.MULTI_2))
        assertEquals(2, started.size)

        advanceTimeBy(4_500L)
        runCurrent()

        // Verify ZERO raw Python IG HTTP follow/like requests occurred — scripts handled IG!
        assertEquals(0, rawIgHttpFollowCalls.get())
        assertEquals(0, rawIgHttpLikeCalls.get())

        // Verify exact ordering per slot: start -> script -> check
        val m1Start = stepOrder.indexOf("start_701")
        val m1Script = stepOrder.indexOf("script_MULTI_1_follow")
        val m1Check = stepOrder.indexOf("check_701")
        assertTrue("Expected start -> script -> check for MULTI_1, got $stepOrder", m1Start in 0 until m1Script && m1Script < m1Check)

        val m2Start = stepOrder.indexOf("start_702")
        val m2Script = stepOrder.indexOf("script_MULTI_2_like")
        val m2Check = stepOrder.indexOf("check_702")
        assertTrue("Expected start -> script -> check for MULTI_2, got $stepOrder", m2Start in 0 until m2Script && m2Script < m2Check)

        // Both multi-slots validated 1 task cleanly
        assertEquals(1, coordinator.slotStates.value[BrowserSlot.MULTI_1]?.completedTotal)
        assertEquals(1, coordinator.slotStates.value[BrowserSlot.MULTI_2]?.completedTotal)
        assertTrue(loggedMessages.any { it.contains("[Python → Script]") })

        coordinator.stopAll("done")
        runCurrent()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun multiSlotLogsExplicitFailureWhenScriptFailsWithoutStoppingSiblingSlot() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val loggedMessages = CopyOnWriteArrayList<String>()

        val client = buildMockHttpClient { url, cookie ->
            when {
                url.contains("instagram.com/api/v1/accounts/current_user") -> {
                    200 to """{"user": {"username": "tester"}, "status": "ok"}"""
                }
                url.contains("pr.social/dashboard") || url.contains("pr.social/my-tasks") -> {
                    200 to """<script id="cab-data" type="application/json">{"balance": 1.0}</script>"""
                }
                url.contains("/start") -> 200 to """{"ok": true}"""
                url.contains("/api-check") -> 200 to """{"ok": true, "message": "Validé"}"""
                url.contains("/api/cabinet/tasks") -> {
                    if (cookie.contains("pr_m1")) {
                        200 to """{"tasks": [{"id": "801", "type": "follow", "platform": "instagram", "target": "https://www.instagram.com/broken_ui/"}]}"""
                    } else {
                        200 to """{"tasks": [{"id": "802", "type": "follow", "platform": "instagram", "target": "https://www.instagram.com/healthy_ui/"}]}"""
                    }
                }
                else -> 200 to """{"ok": true}"""
            }
        }

        val bridge = object : HybridSlotBridge {
            override fun isDomSyncActiveForSlot(slot: BrowserSlot): Boolean = false
            override fun useScriptDrivenIgForSlot(slot: BrowserSlot): Boolean = slot.isTemporary

            override suspend fun executeIgViaSlotScript(
                slot: BrowserSlot,
                targetUrl: String,
                kind: String,
                igCookie: String,
            ): MultiSlotIgScriptResult {
                return if (slot == BrowserSlot.MULTI_1) {
                    MultiSlotIgScriptResult(
                        outcome = AutoTaskEngine.HybridIgFallbackOutcome.FAILED,
                        detail = "Bouton Suivre introuvable sur la page",
                    )
                } else {
                    MultiSlotIgScriptResult(
                        outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                        detail = "Suivi cliqué via auto_ig_follow.js",
                    )
                }
            }

            override suspend fun syncTasksToDomCache(tasks: List<PrTaskItem>, triedIds: Set<String>) = Unit
            override suspend fun executeIgFallback(targetUrl: String, kind: String) =
                AutoTaskEngine.HybridIgFallbackOutcome.FAILED
            override suspend fun verifyPrFallback(targetUrl: String?, kind: String) = false
            override suspend fun runActiveDomWarmupStep(allowLike: Boolean): String? = null
            override fun onPauseDetected(
                slot: BrowserSlot,
                runnerState: AutoRunnerState,
                hint: String,
                rawSeconds: Int,
                bufferedSeconds: Int,
            ) = Unit
            override fun triggerValidationVibration() = Unit
        }

        val gateway = object : SlotCookieGateway {
            override fun getPrCookie(slot: BrowserSlot): String = if (slot == BrowserSlot.MULTI_1) "laravel_session=pr_m1" else "laravel_session=pr_m2"
            override fun getIgCookie(slot: BrowserSlot): String = "sessionid=ig_ok; csrftoken=c"
            override fun onCookiesUpdated(slot: BrowserSlot, site: SiteTarget, updatedCookie: String) = Unit
            override fun onSessionExpired(slot: BrowserSlot, site: SiteTarget, reason: String) = Unit
        }

        val coordinator = MultiSlotTaskCoordinator(
            scope = backgroundScope,
            apiClient = PythonApiClient(client),
            cookieGateway = gateway,
            log = { _, _, _, msg -> loggedMessages.add(msg) },
            onToast = { _ -> },
            ioDispatcher = dispatcher,
            hybridBridge = bridge,
        )

        coordinator.startSlots(listOf(BrowserSlot.MULTI_1, BrowserSlot.MULTI_2))
        advanceTimeBy(4_500L)
        runCurrent()

        assertEquals(0, coordinator.slotStates.value[BrowserSlot.MULTI_1]?.completedTotal)
        assertEquals(1, coordinator.slotStates.value[BrowserSlot.MULTI_2]?.completedTotal)
        assertTrue(
            "Expected explicit script failure log, got $loggedMessages",
            loggedMessages.any { it.contains("Bouton Suivre introuvable sur la page") },
        )
        assertFalse(coordinator.slotStates.value[BrowserSlot.MULTI_1]?.phase == RunnerPhase.NEEDS_LOGIN)

        coordinator.stopAll("done")
        runCurrent()
    }

    private fun buildMockHttpClient(handler: (url: String, cookie: String) -> Pair<Int, String>): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val cookie = req.header("Cookie").orEmpty()
                val (code, body) = handler(req.url.toString(), cookie)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()
    }
}
