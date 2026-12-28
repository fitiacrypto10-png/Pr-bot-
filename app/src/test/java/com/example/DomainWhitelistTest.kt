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
        val allowedGoogle = listOf(
            "https://account.google.com/",
            "https://account.google.com/signin/v2/identifier",
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=123",
            "https://accounts.google.com/v3/signin/identifier",
            "https://accounts.google.fr/accounts/SetOSID",
            "https://accounts.google.co.uk/ServiceLogin",
            "https://signin.google.com/",
            "https://consent.google.com/m",
            "https://consent.youtube.com/m",
            "https://gds.google.com/web/chip",
            "https://oauth2.googleapis.com/token",
            "https://accounts.youtube.com/accounts/SetSID",
            "https://myaccount.google.com/signinoptions/two-step-verification",
            "https://myaccount.google.com/security",
            "https://www.google.com/accounts/AccountChooser",
            "https://www.google.com/o/oauth2/auth",
        )
        allowedGoogle.forEach { url ->
            assertTrue("Expected Google OAuth URL to be allowed: $url", DomainWhitelist.isAllowedGoogleOAuthUrl(url))
            assertTrue("Expected TikTok OAuth URL to allow Google URL: $url", DomainWhitelist.isAllowedTikTokOAuthUrl(url))
            assertFalse("OAuth URL must NOT be in general validateUrl whitelist: $url", DomainWhitelist.validateUrl(url).isAllowed)
        }

        val allowedFacebook = listOf(
            "https://m.facebook.com/login.php?skip_api_login=1",
            "https://www.facebook.com/v19.0/dialog/oauth?client_id=456",
            "https://m.facebook.com/dialog/oauth/confirm/",
            "https://www.facebook.com/checkpoint/12345/",
            "https://m.facebook.com/two_step_verification/authentication/",
            "https://m.facebook.com/privacy/consent/",
        )
        allowedFacebook.forEach { url ->
            assertTrue("Expected Facebook OAuth URL to be allowed for TikTok login: $url", DomainWhitelist.isAllowedFacebookOAuthUrl(url))
            assertTrue("Expected TikTok OAuth URL to allow Facebook URL: $url", DomainWhitelist.isAllowedTikTokOAuthUrl(url))
            assertFalse("OAuth URL must NOT be in general validateUrl whitelist: $url", DomainWhitelist.validateUrl(url).isAllowed)
        }

        val blocked = listOf(
            "https://www.google.com/",
            "https://www.google.com/search?q=test",
            "https://mail.google.com/",
            "https://drive.google.com/",
            "https://maps.google.com/",
            "https://www.youtube.com/watch?v=abc",
            "https://www.facebook.com/",
            "https://www.facebook.com/watch/",
            "https://m.facebook.com/reels/",
            "https://www.facebook.com/marketplace/",
            "https://www.facebook.com/profile.php?id=123",
            "https://www.facebook.com/messages/",
            "https://www.facebook.com/home.php",
            "http://accounts.google.com/o/oauth2/v2/auth",
            "http://account.google.com/",
            "http://m.facebook.com/login.php",
            "https://accounts.google.com@evil.com/login",
            "https://account.google.com.evil.com/",
        )
        blocked.forEach { url ->
            assertFalse("Expected non-login URL to be blocked for TikTok OAuth: $url", DomainWhitelist.isAllowedTikTokOAuthUrl(url))
        }

        // Verify full WebView navigation guard decision
        assertEquals(
            com.example.browser.NavigationDecision.ALLOW,
            com.example.browser.RestrictedWebViewFactory.decideNavigation(
                "https://account.google.com/signin/v2/identifier",
                isMainFrame = true,
                allowGoogleOAuth = true,
            ),
        )
        assertEquals(
            com.example.browser.NavigationDecision.BLOCK_EXTERNAL,
            com.example.browser.RestrictedWebViewFactory.decideNavigation(
                "https://www.google.com/search?q=test",
                isMainFrame = true,
                allowGoogleOAuth = true,
            ),
        )
    }

}
