package com.example

import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainWhitelistTest {

    @Test
    fun allowsOfficialPrSocialAndInstagramHttpsUrls() {
        val pr = DomainWhitelist.validateUrl("https://pr.social/login")
        assertTrue(pr.isAllowed)
        assertEquals(SiteTarget.PR_SOCIAL, pr.matchedSite)

        val prSub = DomainWhitelist.validateUrl("https://app.pr.social/tasks")
        assertTrue(prSub.isAllowed)
        assertEquals(SiteTarget.PR_SOCIAL, prSub.matchedSite)

        val ig = DomainWhitelist.validateUrl("https://www.instagram.com/accounts/login/")
        assertTrue(ig.isAllowed)
        assertEquals(SiteTarget.INSTAGRAM, ig.matchedSite)

        val igMobile = DomainWhitelist.validateUrl("https://m.instagram.com/")
        assertTrue(igMobile.isAllowed)
        assertEquals(SiteTarget.INSTAGRAM, igMobile.matchedSite)
    }

    @Test
    fun blocksExternalSitesAndBypassAttempts() {
        val blockedUrls = listOf(
            "https://google.com",
            "https://youtube.com/watch?v=123",
            "https://evil-instagram.com/login",
            "https://pr.social.attacker.com/",
            "https://pr.social@evil.com/phish",
            "http://pr.social/",
            "http://www.instagram.com/",
            "file:///android_asset/secret.html",
            "javascript:alert(1)",
            "intent://instagram.com/#Intent;end",
            "",
        )
        blockedUrls.forEach { url ->
            val result = DomainWhitelist.validateUrl(url)
            assertFalse("Expected URL to be blocked: $url", result.isAllowed)
        }
    }

    @Test
    fun detectsInstagramAndPrSocialCookies() {
        assertTrue(
            DomainWhitelist.detectSessionFromCookies(
                SiteTarget.INSTAGRAM,
                "csrftoken=abc; ds_user_id=123456; sessionid=xyz"
            )
        )
        assertFalse(
            DomainWhitelist.detectSessionFromCookies(
                SiteTarget.INSTAGRAM,
                "csrftoken=abc; ig_did=xyz"
            )
        )
        assertTrue(
            DomainWhitelist.detectSessionFromCookies(
                SiteTarget.PR_SOCIAL,
                "laravel_session=eyJpdiI6; XSRF-TOKEN=abc"
            )
        )
        assertFalse(
            DomainWhitelist.detectSessionFromCookies(
                SiteTarget.PR_SOCIAL,
                "theme=dark; lang=fr"
            )
        )
    }

    @Test
    fun allowsOnlyAuthFacebookAndGoogleUrlsForTikTokLogin() {
        val allowed = listOf(
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=123",
            "https://accounts.google.com/v3/signin/identifier",
            "https://consent.google.com/m",
            "https://accounts.youtube.com/accounts/SetSID",
            "https://myaccount.google.com/signinoptions/two-step-verification",
            "https://m.facebook.com/login.php?skip_api_login=1",
            "https://www.facebook.com/v19.0/dialog/oauth?client_id=456",
            "https://m.facebook.com/dialog/oauth/confirm/",
            "https://www.facebook.com/checkpoint/12345/",
            "https://m.facebook.com/two_step_verification/authentication/",
            "https://m.facebook.com/privacy/consent/",
        )
        allowed.forEach { url ->
            assertTrue("Expected TikTok OAuth URL to be allowed: $url", DomainWhitelist.isAllowedTikTokOAuthUrl(url))
            assertFalse("OAuth URL must NOT be in general validateUrl whitelist: $url", DomainWhitelist.validateUrl(url).isAllowed)
        }

        val blocked = listOf(
            "https://www.google.com/search?q=test",
            "https://mail.google.com/",
            "https://www.youtube.com/watch?v=abc",
            "https://myaccount.google.com/personal-info",
            "https://www.facebook.com/",
            "https://www.facebook.com/watch/",
            "https://m.facebook.com/reels/",
            "https://www.facebook.com/marketplace/",
            "https://www.facebook.com/profile.php?id=123",
            "https://www.facebook.com/messages/",
            "https://www.facebook.com/home.php",
            "http://accounts.google.com/o/oauth2/v2/auth",
            "http://m.facebook.com/login.php",
            "https://accounts.google.com@evil.com/login",
        )
        blocked.forEach { url ->
            assertFalse("Expected non-login URL to be blocked for TikTok OAuth: $url", DomainWhitelist.isAllowedTikTokOAuthUrl(url))
        }
    }

}
