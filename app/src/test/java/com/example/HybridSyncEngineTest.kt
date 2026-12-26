package com.example

import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.HybridSlotBridge
import com.example.browser.MultiSlotTaskCoordinator
import com.example.browser.PrTaskItem
import com.example.browser.PythonApiClient
import com.example.browser.SlotCookieGateway
import com.example.browser.TaskMode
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HybridSyncEngineTest {

    @Test
    fun sortAndFilterCandidatesMatchesDomAutoSelectPriority() {
        val sample = listOf(
            PrTaskItem(id = "1", kind = "like", platform = "instagram", targetUrl = "https://www.instagram.com/p/A/", reward = 0.004),
            PrTaskItem(id = "2", kind = "follow", platform = "instagram", targetUrl = "https://www.instagram.com/user_b/", reward = 0.003),
            PrTaskItem(id = "3", kind = "follow", platform = "instagram", targetUrl = "https://www.instagram.com/user_c/", reward = 0.005, isScreenshot = true),
            PrTaskItem(id = "4", kind = "like", platform = "instagram", targetUrl = "https://www.instagram.com/p/D/", reward = 0.002, isInProgress = true),
            PrTaskItem(id = "5", kind = "follow", platform = "other", targetUrl = "https://example.com/x", reward = 0.010),
            PrTaskItem(id = "6", kind = "follow", platform = "instagram", targetUrl = "https://www.instagram.com/user_e/", reward = 0.004),
            PrTaskItem(id = "7", kind = "follow", platform = "instagram", targetUrl = "https://www.instagram.com/user_tried/", reward = 0.009),
        )

        val sortedAll = PythonApiClient.sortAndFilterCandidates(
            tasks = sample,
            mode = TaskMode.FOLLOW_THEN_LIKE,
            followPaused = false,
            excludedIds = setOf("7"),
        )
        // Expected order: in_progress (#4), then #6 (0.004 follow beats 0.004 like #1), then #1 (0.004 like), then #2 (0.003 follow).
        // #3 (screenshot), #5 (other platform), #7 (excluded) must be filtered out.
        assertEquals(listOf("4", "6", "1", "2"), sortedAll.map { it.id })

        val sortedFollowPaused = PythonApiClient.sortAndFilterCandidates(
            tasks = sample,
            mode = TaskMode.FOLLOW_THEN_LIKE,
            followPaused = true,
            excludedIds = emptySet(),
        )
        assertEquals(listOf("4", "1"), sortedFollowPaused.map { it.id })
    }

    @Test
    fun fetchPrCombinedStatsAndIgUsernameParseDashboardMyTasksAndAccount() {
        val nowSec = System.currentTimeMillis() / 1000L
        val client = buildMockHttpClient { url, _ ->
            when {
                url.contains("instagram.com/api/v1/accounts/current_user") -> {
                    200 to """{"user": {"username": "hybrid_tester_99"}, "status": "ok"}"""
                }
                url.contains("pr.social/dashboard") -> {
                    200 to """
                        <script id="cab-data" type="application/json">
                        {"balance": 3.45, "summary": {"today_gain": 0.42, "today_count": 28, "paid_total": 12.80}}
                        </script>
                    """.trimIndent()
                }
                url.contains("pr.social/my-tasks") -> {
                    200 to """
                        <script id="cab-data" type="application/json">
                        {
                          "balance": 3.45,
                          "summary": {"pending_review": 4, "approved": 110, "rejected": 2},
                          "rows": [
                            {"id": 1, "updated_at": ${nowSec - 300}},
                            {"id": 2, "updated_at": ${nowSec - 1800}},
                            {"id": 3, "updated_at": ${nowSec - 7200}}
                          ]
                        }
                        </script>
                    """.trimIndent()
                }
                else -> 404 to "{}"
            }
        }
        val api = PythonApiClient(client)
        val (username, _) = api.fetchIgUsername("sessionid=ig_ok; csrftoken=csrf_ok")
        assertEquals("hybrid_tester_99", username)

        val (stats, expired, _) = api.fetchPrCombinedStats("laravel_session=pr_ok", readDashboard = true)
        assertFalse(expired)
        assertNotNull(stats)
        assertEquals(3.45, stats!!.balance!!, 0.001)
        assertEquals(0.42, stats.todayGain!!, 0.001)
        assertEquals(28, stats.todayCount)
        assertEquals(12.80, stats.paidTotal!!, 0.001)
        assertEquals(4, stats.verifying)
        assertEquals(110, stats.validated)
        assertEquals(2, stats.rejected)
        assertEquals(2, stats.lastHourCount) // 2 tasks within the last 60 minutes
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun hybridBridgeSyncsTasksFallsBackToDomAndRespectsSlotIsolation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = buildMockHttpClient { url, cookie ->
            when {
                url.contains("instagram.com/api/v1/accounts/current_user") -> {
                    val name = if (cookie.contains("ig_m1")) "multi_one_ig" else "principal_ig"
                    200 to """{"user": {"username": "$name"}, "status": "ok"}"""
                }
                url.contains("pr.social/dashboard") -> {
                    200 to """<script id="cab-data" type="application/json">{"balance": 2.0, "summary": {"today_count": 5, "today_gain": 0.15}}</script>"""
                }
                url.contains("pr.social/my-tasks") -> {
                    200 to """<script id="cab-data" type="application/json">{"balance": 2.0, "summary": {"approved": 12, "pending_review": 1}}</script>"""
                }
                url.contains("/api/cabinet/tasks/501/start") ||
                    url.contains("/api/cabinet/tasks/502/start") -> {
                    200 to """{"ok": true}"""
                }
                url.contains("/api/cabinet/tasks/501/api-check") -> {
                    // Simulate PR JSON check saying not completed so Hybrid triggers verifyPrFallback on PRINCIPAL
                    200 to """{"ok": false, "message": "not completed yet"}"""
                }
                url.contains("/api/cabinet/tasks/502/api-check") -> {
                    200 to """{"ok": true, "message": "Validé"}"""
                }
                url.contains("/api/cabinet/tasks") -> {
                    when {
                        cookie.contains("pr_main") -> {
                            200 to """{"tasks": [{"id": "501", "type": "follow", "platform": "instagram", "target": "https://www.instagram.com/creator_dom_sync/", "reward": 0.005}]}"""
                        }
                        cookie.contains("pr_m1") -> {
                            200 to """{"tasks": [{"id": "502", "type": "follow", "platform": "instagram", "target": "https://www.instagram.com/creator_m1_pure/", "reward": 0.004}]}"""
                        }
                        else -> 401 to "{}"
                    }
                }
                url.contains("web_profile_info") -> {
                    if (cookie.contains("ig_main")) {
                        // Force HTTP IG lookup failure on PRINCIPAL so Hybrid DOM IG fallback takes over
                        500 to """{"message": "temporary http error"}"""
                    } else {
                        // MULTI_1 succeeds strictly via headless HTTP without touching DOM
                        200 to """{"data": {"user": {"id": "888", "followed_by_viewer": false}}}"""
                    }
                }
                url.contains("/friendships/create/") -> {
                    200 to """{"status": "ok", "friendship_status": {"following": true}}"""
                }
                else -> 200 to """{"ok": true}"""
            }
        }

        val syncedTaskIds = CopyOnWriteArrayList<String>()
        val igFallbackUrls = CopyOnWriteArrayList<String>()
        val prVerifyFallbackUrls = CopyOnWriteArrayList<String>()
        val vibrationCount = AtomicInteger(0)

        val bridge = object : HybridSlotBridge {
            override fun isDomSyncActiveForSlot(slot: BrowserSlot): Boolean = slot == BrowserSlot.PRINCIPAL

            override suspend fun syncTasksToDomCache(tasks: List<PrTaskItem>, triedIds: Set<String>) {
                syncedTaskIds.addAll(tasks.map { it.id })
            }

            override suspend fun executeIgFallback(
                targetUrl: String,
                kind: String,
            ): AutoTaskEngine.HybridIgFallbackOutcome {
                igFallbackUrls.add(targetUrl)
                return AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS
            }

            override suspend fun verifyPrFallback(targetUrl: String?, kind: String): Boolean {
                prVerifyFallbackUrls.add(targetUrl.orEmpty())
                return true
            }

            override suspend fun runActiveDomWarmupStep(allowLike: Boolean): String? = null

            override fun onPauseDetected(
                slot: BrowserSlot,
                runnerState: AutoRunnerState,
                hint: String,
                rawSeconds: Int,
                bufferedSeconds: Int,
            ) = Unit

            override fun triggerValidationVibration() {
                vibrationCount.incrementAndGet()
            }
        }

        val gateway = object : SlotCookieGateway {
            override fun getPrCookie(slot: BrowserSlot): String = when (slot) {
                BrowserSlot.PRINCIPAL -> "laravel_session=pr_main"
                BrowserSlot.MULTI_1 -> "laravel_session=pr_m1"
                BrowserSlot.MULTI_2 -> ""
            }

            override fun getIgCookie(slot: BrowserSlot): String = when (slot) {
                BrowserSlot.PRINCIPAL -> "sessionid=ig_main; csrftoken=c1"
                BrowserSlot.MULTI_1 -> "sessionid=ig_m1; csrftoken=c2"
                BrowserSlot.MULTI_2 -> ""
            }

            override fun onCookiesUpdated(slot: BrowserSlot, site: SiteTarget, updatedCookie: String) = Unit
            override fun onSessionExpired(slot: BrowserSlot, site: SiteTarget, reason: String) = Unit
        }

        val coordinator = MultiSlotTaskCoordinator(
            scope = backgroundScope,
            apiClient = PythonApiClient(client),
            cookieGateway = gateway,
            log = { _, _, _, _ -> },
            onToast = { _ -> },
            ioDispatcher = dispatcher,
            hybridBridge = bridge,
        )
        coordinator.setVibrationEnabled(true)

        val started = coordinator.startSlots(listOf(BrowserSlot.PRINCIPAL, BrowserSlot.MULTI_1))
        assertEquals(2, started.size)

        // Advance virtual time past 4.2s anti-reject window
        advanceTimeBy(4_500L)
        runCurrent()

        val states = coordinator.slotStates.value
        assertEquals("principal_ig", states[BrowserSlot.PRINCIPAL]?.igUsername)
        assertEquals("multi_one_ig", states[BrowserSlot.MULTI_1]?.igUsername)
        assertEquals(1, states[BrowserSlot.PRINCIPAL]?.completedTotal)
        assertEquals(1, states[BrowserSlot.MULTI_1]?.completedTotal)

        // DOM cache & fallbacks ran ONLY for PRINCIPAL, never touching MULTI_1
        assertTrue(syncedTaskIds.contains("501"))
        assertFalse(syncedTaskIds.contains("502"))
        assertEquals(listOf("https://www.instagram.com/creator_dom_sync/"), igFallbackUrls.toList())
        assertEquals(listOf("https://www.instagram.com/creator_dom_sync/"), prVerifyFallbackUrls.toList())
        assertEquals(2, vibrationCount.get())

        coordinator.stopAll("test finished")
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
