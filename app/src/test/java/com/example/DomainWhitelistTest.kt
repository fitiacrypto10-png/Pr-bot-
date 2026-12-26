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

}
