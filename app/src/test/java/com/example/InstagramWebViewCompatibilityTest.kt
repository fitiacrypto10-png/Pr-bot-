package com.example

import com.example.browser.NavigationDecision
import com.example.browser.RestrictedWebViewFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramWebViewCompatibilityTest {

    @Test
    fun allowsMainFrameInstagramAndPrSocialHttpsUrls() {
        val allowedMainFrameUrls = listOf(
            "https://www.instagram.com/",
            "https://www.instagram.com/accounts/login/",
            "https://www.instagram.com/accounts/login/?next=%2F",
            "https://m.instagram.com/",
            "https://accountscenter.instagram.com/",
            "https://pr.social/tasks",
            "https://pr.social/login?next=%2Ftasks",
        )
        allowedMainFrameUrls.forEach { url ->
            assertEquals(
                "Expected main-frame URL to be allowed: $url",
                NavigationDecision.ALLOW,
                RestrictedWebViewFactory.decideNavigation(url, isMainFrame = true),
            )
        }
    }

    @Test
    fun blocksExternalAndInsecureMainFrameUrls() {
        val blockedMainFrameUrls = listOf(
            "https://google.com/",
            "https://evil.com/",
            "https://evil-instagram.com/accounts/login/",
            "https://pr.social@evil.com/phish",
            "http://www.instagram.com/",
            "http://pr.social/tasks",
        )
        blockedMainFrameUrls.forEach { url ->
            assertEquals(
                "Expected main-frame URL to be blocked: $url",
                NavigationDecision.BLOCK_EXTERNAL,
                RestrictedWebViewFactory.decideNavigation(url, isMainFrame = true),
            )
        }
    }

    @Test
    fun allowsInstagramRequiredSubframesJustLikeChrome() {
        val requiredSubframes = listOf(
            "https://www.facebook.com/ig_xsite_user_info/",
            "https://static.cdninstagram.com/rsrc.php/v3/ab/l/0,cross/test.js",
            "https://www.fbsbx.com/captcha/recaptcha/iframe/",
            "https://connect.facebook.net/en_US/fbevents.js",
        )
        requiredSubframes.forEach { url ->
            assertEquals(
                "Expected subframe URL to be allowed: $url",
                NavigationDecision.ALLOW,
                RestrictedWebViewFactory.decideNavigation(url, isMainFrame = false),
            )
        }
    }

    @Test
    fun allowsInternalWebViewVirtualSchemes() {
        val internalSchemes = listOf(
            "about:blank",
            "data:text/html,ok",
            "blob:https://www.instagram.com/1234-5678",
            "javascript:void(0)",
        )
        internalSchemes.forEach { url ->
            assertEquals(
                "Expected virtual scheme to be allowed: $url",
                NavigationDecision.ALLOW,
                RestrictedWebViewFactory.decideNavigation(url, isMainFrame = true),
            )
            assertEquals(
                "Expected virtual scheme in subframe to be allowed: $url",
                NavigationDecision.ALLOW,
                RestrictedWebViewFactory.decideNavigation(url, isMainFrame = false),
            )
        }
    }

    @Test
    fun ignoresNativeAppDeepLinksSilently() {
        val deepLinks = listOf(
            "intent://instagram.com/_u/test/#Intent;package=com.instagram.android;scheme=https;end",
            "intent://t.me/channel/#Intent;package=org.telegram.messenger;scheme=https;end",
            "instagram://login",
            "instagram://user?username=testuser",
            "tg://resolve?domain=testchannel",
            "telegram://resolve?domain=testchannel",
            "fb://profile/123",
            "whatsapp://send?text=hi",
            "mailto:test@example.com",
            "tel:+33600000000",
            "market://details?id=com.instagram.android",
            "",
            "   ",
            null,
        )
        deepLinks.forEach { url ->
            assertEquals(
                "Expected deep-link/empty URL to be ignored silently (main frame): $url",
                NavigationDecision.IGNORE_SILENTLY,
                RestrictedWebViewFactory.decideNavigation(url, isMainFrame = true),
            )
            assertEquals(
                "Expected deep-link/empty URL to be ignored silently (subframe): $url",
                NavigationDecision.IGNORE_SILENTLY,
                RestrictedWebViewFactory.decideNavigation(url, isMainFrame = false),
            )
        }
        assertEquals(
            NavigationDecision.BLOCK_EXTERNAL,
            RestrictedWebViewFactory.decideNavigation("https://t.me/somechannel", isMainFrame = true),
        )
    }

    @Test
    fun resolvesInAppInstagramUrlsFromDeepLinksWithoutLeavingApp() {
        assertEquals(
            "https://www.instagram.com/alice_1/",
            RestrictedWebViewFactory.resolveInAppUrlFromDeepLink(
                "intent://instagram.com/_u/alice_1/#Intent;package=com.instagram.android;scheme=https;end",
            ),
        )
        assertEquals(
            "https://www.instagram.com/p/C12345/",
            RestrictedWebViewFactory.resolveInAppUrlFromDeepLink(
                "intent://www.instagram.com/p/C12345/#Intent;package=com.instagram.android;S.browser_fallback_url=https%3A%2F%2Fwww.instagram.com%2Fp%2FC12345%2F;end",
            ),
        )
        assertEquals(
            "https://www.instagram.com/bob_99/",
            RestrictedWebViewFactory.resolveInAppUrlFromDeepLink("instagram://user?username=bob_99"),
        )
        assertEquals(
            null,
            RestrictedWebViewFactory.resolveInAppUrlFromDeepLink("tg://resolve?domain=channel"),
        )
        assertEquals(
            null,
            RestrictedWebViewFactory.resolveInAppUrlFromDeepLink(
                "intent://t.me/channel#Intent;package=org.telegram.messenger;scheme=https;end",
            ),
        )
    }

    @Test
    fun sanitizesWebViewUserAgentAcrossAndroidVersions() {
        val samples = listOf(
            "7" to "Mozilla/5.0 (Linux; Android 7.0; Nexus 5X Build/NBD90W; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/95.0.4638.74 Mobile Safari/537.36",
            "10" to "Mozilla/5.0 (Linux; Android 10; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/120.0.6099.230 Mobile Safari/537.36",
            "11" to "Mozilla/5.0 (Linux; Android 11; Redmi Note 10 Build/RKQ1.201022.002; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36",
            "13" to "Mozilla/5.0 (Linux; Android 13; Pixel 7 Build/TD1A.220804.031; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/133.0.6943.49 Mobile Safari/537.36",
            "14" to "Mozilla/5.0 (Linux; Android 14; SM-S918B Build/UP1A.231005.007; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/134.0.6998.135 Mobile Safari/537.36",
            "15" to "Mozilla/5.0 (Linux; Android 15; Pixel 9 Build/AP3A.241005.015; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/135.0.7049.79 Mobile Safari/537.36",
        )
        samples.forEach { (androidVer, rawUa) ->
            val cleaned = RestrictedWebViewFactory.sanitizeWebViewUserAgent(rawUa)
            assertFalse("UA for Android $androidVer must not contain '; wv': $cleaned", cleaned.contains("; wv"))
            assertFalse("UA for Android $androidVer must not contain 'Version/4.0': $cleaned", cleaned.contains("Version/4.0"))
            assertTrue("UA for Android $androidVer must preserve Android version: $cleaned", cleaned.contains("Android $androidVer"))
            assertTrue("UA for Android $androidVer must preserve Chrome token: $cleaned", cleaned.contains("Chrome/"))
            assertTrue("UA for Android $androidVer must preserve Mobile Safari: $cleaned", cleaned.contains("Mobile Safari/537.36"))
        }
    }

    @Test
    fun cleansInstagramMtnLoginQueryForRecovery() {
        assertEquals(
            "https://www.instagram.com/accounts/login/",
            RestrictedWebViewFactory.cleanRecoveryUrl(
                com.example.domain.SiteTarget.INSTAGRAM,
                "https://www.instagram.com/accounts/login/?mtn",
            ),
        )
        assertEquals(
            "https://www.instagram.com/accounts/login/",
            RestrictedWebViewFactory.cleanRecoveryUrl(
                com.example.domain.SiteTarget.INSTAGRAM,
                "https://www.instagram.com/accounts/login/?hl=fr&mtn=1",
            ),
        )
        assertEquals(
            "https://www.instagram.com/",
            RestrictedWebViewFactory.cleanRecoveryUrl(
                com.example.domain.SiteTarget.INSTAGRAM,
                "https://evil.com/phish",
            ),
        )
        assertEquals(
            "https://pr.social/tasks",
            RestrictedWebViewFactory.cleanRecoveryUrl(
                com.example.domain.SiteTarget.PR_SOCIAL,
                "https://pr.social/tasks",
            ),
        )
    }
}
