package com.example

import com.example.browser.CabTaskStatus
import com.example.browser.PrSmartSessionTracker
import com.example.browser.WebViewApiHooks
import com.example.data.CookieCodec
import com.example.domain.SiteTarget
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
class CookieAndSmartEngineTest {

    @Test
    fun cookieCodecParsesAllFormatsAndFiltersMetaAttributes() {
        val sikukiJson = """
            [
              {"name": "sessionid", "value": "555%3Aabc%3A21", "domain": ".instagram.com", "httpOnly": true},
              {"name": "ds_user_id", "value": "987654321", "domain": ".instagram.com"},
              {"name": "csrftoken", "value": "csrf123"}
            ]
        """.trimIndent()
        val fromArray = CookieCodec.parseCookieInput(sikukiJson)
        assertEquals(3, fromArray.size)
        assertEquals("IG #987654321", CookieCodec.extractSuggestedAccountLabel(SiteTarget.INSTAGRAM, fromArray))
        assertEquals(
            "sessionid=555%3Aabc%3A21; ds_user_id=987654321; csrftoken=csrf123",
            CookieCodec.buildCookieHeader(fromArray),
        )

        val headerRaw = "Cookie: sid_tt=tt9988; uid_tt=112233445566; Path=/; HttpOnly; SameSite=Lax"
        val fromHeader = CookieCodec.parseCookieInput(headerRaw)
        assertEquals(listOf("sid_tt" to "tt9988", "uid_tt" to "112233445566"), fromHeader)
        assertEquals("TikTok #11223344", CookieCodec.extractSuggestedAccountLabel(SiteTarget.TIKTOK, fromHeader))

        val nestedJson = """{"cookies":[{"name":"pr_session","value":"pr_tok_77"}]}"""
        val fromNested = CookieCodec.parseCookieInput(nestedJson)
        assertEquals(listOf("pr_session" to "pr_tok_77"), fromNested)
        assertEquals("Compte PR.SOCIAL", CookieCodec.extractSuggestedAccountLabel(SiteTarget.PR_SOCIAL, fromNested))

        val netscape = """
            # Netscape HTTP Cookie File
            .instagram.com	TRUE	/	TRUE	1800000000	sessionid	net_sess_1
            .instagram.com	TRUE	/	FALSE	1800000000	ds_user_id	424242
        """.trimIndent()
        val fromNetscape = CookieCodec.parseCookieInput(netscape)
        assertEquals(listOf("sessionid" to "net_sess_1", "ds_user_id" to "424242"), fromNetscape)
    }

    @Test
    fun smartTrackerManagesIgShieldFollowPauseAndTaskTtl() {
        val tracker = PrSmartSessionTracker()
        val t0 = 1_700_000_000_000L

        val softSecs = tracker.engageIgShield("feedback_required", nowMs = t0)
        assertEquals(PrSmartSessionTracker.IG_SHIELD_SOFT_SECONDS, softSecs)
        assertEquals("Feedback IG", tracker.igShieldReason)
        assertTrue(tracker.isIgShieldActive(t0 + 60_000L))

        val hardSecs = tracker.engageIgShield("checkpoint_required", nowMs = t0)
        assertEquals(PrSmartSessionTracker.IG_SHIELD_HARD_SECONDS, hardSecs)
        assertEquals("Checkpoint IG", tracker.igShieldReason)

        val pauseSecs = tracker.pauseFollowsForReview(nowMs = t0)
        assertEquals(PrSmartSessionTracker.FOLLOW_REVIEW_PAUSE_SECONDS, pauseSecs)
        assertTrue(tracker.isFollowReviewPaused(t0 + 30_000L))
        assertFalse(tracker.isFollowReviewPaused(t0 + 5 * 60_000L))

        tracker.recordIgHttpAlert(429, "1800")
        val alert = tracker.consumePendingIgHttpAlert()
        assertNotNull(alert)
        assertEquals(429, alert?.first)
        assertEquals(1800, alert?.second)
        assertNull(tracker.consumePendingIgHttpAlert())

        tracker.rememberTaskKey("id:42", ttlMs = 10_000L, nowMs = t0)
        tracker.rememberTaskKey("id:99", ttlMs = 60_000L, nowMs = t0)
        assertEquals(setOf("id:42", "id:99"), tracker.activeTaskKeys(t0 + 5_000L))
        assertEquals(setOf("id:99"), tracker.activeTaskKeys(t0 + 15_000L))
        tracker.removeTaskKey("id:99")
        assertTrue(tracker.activeTaskKeys(t0 + 15_000L).isEmpty())

        assertEquals(30, PrSmartSessionTracker.parseRetryAfterSeconds("", fallbackSeconds = 30))
        assertEquals(95, PrSmartSessionTracker.parseRetryAfterSeconds("95s", fallbackSeconds = 30))
        assertEquals(CabTaskStatus.VERIFYING, PrSmartSessionTracker.classifyCabRowStatus("pending_review"))
        assertEquals(CabTaskStatus.APPROVED, PrSmartSessionTracker.classifyCabRowStatus("approved"))
        assertEquals(CabTaskStatus.REJECTED, PrSmartSessionTracker.classifyCabRowStatus("rejected"))
        assertEquals(CabTaskStatus.IN_PROGRESS, PrSmartSessionTracker.classifyCabRowStatus("in_progress"))
    }

    @Test
    fun bundledAssetsAndApiHooksExposeSmartShieldAndCabDataParsers() {
        val ctx = RuntimeEnvironment.getApplication()
        fun asset(name: String): String =
            ctx.assets.open("scripts/$name").bufferedReader().use { it.readText() }

        val stats = asset("auto_stats.js")
        val select = asset("auto_select.js")
        val verify = asset("auto_verify.js")
        val igFollow = asset("auto_ig_follow.js")

        assertTrue(stats.contains("cab-data"))
        assertTrue(select.contains("follow_review_lock"))
        assertTrue(select.contains("rate_429"))
        assertTrue(verify.contains("api-check"))
        assertTrue(igFollow.contains("__pbIgBlockFlag"))
        assertTrue(WebViewApiHooks.IG_SHIELD_HOOK_JS.contains("feedback_required"))
        assertTrue(WebViewApiHooks.PR_API_HOOK_JS.contains("__pbLastPrApi"))
        assertTrue(WebViewApiHooks.PR_API_HOOK_JS.contains("followLock"))
        assertTrue(WebViewApiHooks.PR_API_HOOK_JS.contains("eligible"))
    }
}
