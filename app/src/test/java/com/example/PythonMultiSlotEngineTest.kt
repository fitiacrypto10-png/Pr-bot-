package com.example

import com.example.browser.MultiSlotTaskCoordinator
import com.example.browser.PrCheckResult
import com.example.browser.PythonApiClient
import com.example.browser.RunnerPhase
import com.example.browser.SlotCookieGateway
import com.example.data.BrowserSlot
import com.example.data.SessionPreferences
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PythonMultiSlotEngineTest {

    @Test
    fun shortcodeMediaIdAndUrlExtractorsWorkCleanly() {
        // Real IG base64 decoding: 'B' -> 1, 'C' -> 2, 'BA' -> 64
        assertEquals("1", PythonApiClient.shortcodeToMediaId("B"))
        assertEquals("2", PythonApiClient.shortcodeToMediaId("C"))
        assertEquals("64", PythonApiClient.shortcodeToMediaId("BA"))
        assertNull(PythonApiClient.shortcodeToMediaId("invalid!chars"))

        assertEquals(
            "CxAbCd12345",
            PythonApiClient.extractShortcodeFromUrl("https://www.instagram.com/reel/CxAbCd12345/?igsh=foo"),
        )
        assertEquals(
            "creator_name",
            PythonApiClient.extractUsernameFromUrl("https://www.instagram.com/creator_name/?utm_source=ig"),
        )
        assertNull(PythonApiClient.extractUsernameFromUrl("https://www.instagram.com/pr.social/"))
        assertEquals(
            "like",
            PythonApiClient.classifyTaskKind("instagram_like", "https://www.instagram.com/p/CxAbCd12345/"),
        )
        assertEquals(
            "follow",
            PythonApiClient.classifyTaskKind("follow", "https://www.instagram.com/creator_name/"),
        )
    }

    @Test
    fun cabDataParserAndCookieMergeKeepSessionsIsolated() {
        val html = """
            <html><head></head><body>
            <script id="cab-data" type="application/json">
              {"balance": 4.25, "summary": {"pending_review": 2, "approved": 19, "rejected": 1}}
            </script>
            </body></html>
        """.trimIndent()
        val json = PythonApiClient.extractCabDataJson(html)
        assertNotNull(json)
        val stats = PythonApiClient.extractStatsFromCab(json!!)
        assertEquals(4.25, stats.balance!!, 0.001)
        assertEquals(2, stats.verifying)
        assertEquals(19, stats.validated)
        assertEquals(1, stats.rejected)

        val merged = PythonApiClient.mergeSetCookies(
            existingHeader = "laravel_session=old_val; csrftoken=abc",
            setCookieHeaders = listOf("laravel_session=new_val; Path=/; HttpOnly", "XSRF-TOKEN=xsrf123; Path=/"),
        )
        val map = PythonApiClient.parseCookieMap(merged)
        assertEquals("new_val", map["laravel_session"])
        assertEquals("abc", map["csrftoken"])
        assertEquals("xsrf123", map["XSRF-TOKEN"])
    }

    @Test
    fun domScriptsPausedAndRapidEngineDefaultTrueAndPersistAcrossClear() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = SessionPreferences(ctx)
        assertTrue(prefs.domScriptsPaused)
        assertTrue(prefs.useRapidJsonEngine)

        prefs.domScriptsPaused = false
        prefs.useRapidJsonEngine = false
        prefs.clearAll()

        assertFalse(prefs.domScriptsPaused)
        assertFalse(prefs.useRapidJsonEngine)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun coordinatorRunsThreeBrowsersConcurrentlyWithStrictCookieIsolation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = buildMockHttpClient { url, cookie ->
            when {
                url.contains("/my-tasks") -> {
                    200 to """<script id="cab-data" type="application/json">{"balance": 1.5, "summary": {"approved": 5}}</script>"""
                }
                url.contains("/api/cabinet/tasks/101/start") ||
                    url.contains("/api/cabinet/tasks/202/start") ||
                    url.contains("/api/cabinet/tasks/303/start") -> {
                    200 to """{"ok": true}"""
                }
                url.contains("/api-check") -> {
                    200 to """{"ok": true, "message": "Validé"}"""
                }
                url.contains("/api/cabinet/tasks") -> {
                    // Simulate MULTI_1 session expiring while PRINCIPAL & MULTI_2 succeed
                    when {
                        cookie.contains("pr_m1_tok") -> 401 to """{"error": "unauthenticated"}"""
                        cookie.contains("pr_main_tok") -> 200 to """{"tasks": [{"id": "101", "type": "follow", "platform": "instagram", "target": "https://www.instagram.com/target_a/"}]}"""
                        cookie.contains("pr_m2_tok") -> 200 to """{"tasks": [{"id": "303", "type": "like", "platform": "instagram", "target": "https://www.instagram.com/p/C/"}]}"""
                        else -> 401 to "{}"
                    }
                }
                url.contains("web_profile_info") -> {
                    200 to """{"data": {"user": {"id": "777", "followed_by_viewer": false}}}"""
                }
                url.contains("/friendships/create/") -> {
                    200 to """{"status": "ok", "friendship_status": {"following": true}}"""
                }
                url.contains("/web/likes/") -> {
                    200 to """{"status": "ok"}"""
                }
                else -> 200 to """{"ok": true}"""
            }
        }

        val apiClient = PythonApiClient(client)
        val expiredEvents = ConcurrentHashMap<BrowserSlot, SiteTarget>()
        val gateway = object : SlotCookieGateway {
            override fun getPrCookie(slot: BrowserSlot): String = when (slot) {
                BrowserSlot.PRINCIPAL -> "laravel_session=pr_main_tok"
                BrowserSlot.MULTI_1 -> "laravel_session=pr_m1_tok"
                BrowserSlot.MULTI_2 -> "laravel_session=pr_m2_tok"
            }

            override fun getIgCookie(slot: BrowserSlot): String = when (slot) {
                BrowserSlot.PRINCIPAL -> "sessionid=ig_main; csrftoken=c1"
                BrowserSlot.MULTI_1 -> "sessionid=ig_m1; csrftoken=c2"
                BrowserSlot.MULTI_2 -> "sessionid=ig_m2; csrftoken=c3"
            }

            override fun onCookiesUpdated(slot: BrowserSlot, site: SiteTarget, updatedCookie: String) = Unit

            override fun onSessionExpired(slot: BrowserSlot, site: SiteTarget, reason: String) {
                expiredEvents[slot] = site
            }
        }

        val coordinator = MultiSlotTaskCoordinator(
            scope = backgroundScope,
            apiClient = apiClient,
            cookieGateway = gateway,
            log = { _, _, _, _ -> },
            onToast = { _ -> },
            ioDispatcher = dispatcher,
        )

        val started = coordinator.startSlots(BrowserSlot.entries)
        assertEquals(3, started.size)

        // Advance time beyond the 3s post-action wait before verify
        advanceTimeBy(4_200L)
        runCurrent()

        val states = coordinator.slotStates.value
        assertEquals(SiteTarget.PR_SOCIAL, expiredEvents[BrowserSlot.MULTI_1])
        assertEquals(RunnerPhase.NEEDS_LOGIN, states[BrowserSlot.MULTI_1]?.phase)
        assertFalse(coordinator.runningSlots.value.contains(BrowserSlot.MULTI_1))

        // Meanwhile PRINCIPAL and MULTI_2 completed 1 task independently and kept running
        assertEquals(1, states[BrowserSlot.PRINCIPAL]?.completedTotal)
        assertEquals(1, states[BrowserSlot.MULTI_2]?.completedTotal)
        assertTrue(coordinator.runningSlots.value.contains(BrowserSlot.PRINCIPAL))
        assertTrue(coordinator.runningSlots.value.contains(BrowserSlot.MULTI_2))

        coordinator.stopAll("test done")
        runCurrent()
        assertTrue(coordinator.runningSlots.value.isEmpty())
    }

    @Test
    fun checkPrTaskClassifiesTooFastAndFollowReviewLock() {
        val tooFastClient = PythonApiClient(
            buildMockHttpClient { _, _ -> 200 to """{"ok": false, "code": "too_fast", "wait_seconds": 4}""" }
        )
        val fastRes = tooFastClient.checkPrTask("55", "laravel_session=ok")
        assertTrue(fastRes is PrCheckResult.TooFast)
        assertEquals(4, (fastRes as PrCheckResult.TooFast).waitSeconds)

        val reviewClient = PythonApiClient(
            buildMockHttpClient { _, _ -> 200 to """{"ok": false, "message": "Follows are currently being checked"}""" }
        )
        val revRes = reviewClient.checkPrTask("55", "laravel_session=ok")
        assertTrue(revRes is PrCheckResult.FollowReviewLock)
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
