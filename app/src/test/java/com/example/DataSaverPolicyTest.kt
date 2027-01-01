package com.example

import com.example.browser.DataSaverAction
import com.example.browser.DataSaverPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSaverPolicyTest {

    @Test
    fun blocksVideosReelsAudioAndByteRangeSegments() {
        val igPage = "https://www.instagram.com/someuser/"
        assertEquals(
            DataSaverAction.BLOCK_EMPTY_MEDIA,
            DataSaverPolicy.evaluate(
                url = "https://instagram.falg1-2.fna.fbcdn.net/o1/v/t16/f2/m82/video.mp4?bytestart=0&byteend=512000",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.BLOCK_EMPTY_MEDIA,
            DataSaverPolicy.evaluate(
                url = "https://scontent.cdninstagram.com/v/t50.2886-16/reel_chunk.m4s",
                isMainFrame = false,
                pageUrl = igPage,
                acceptHeader = "video/mp4",
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.BLOCK_EMPTY_MEDIA,
            DataSaverPolicy.evaluate(
                url = "https://cdn.example.com/audio.mp3",
                isMainFrame = false,
                pageUrl = igPage,
                acceptHeader = "audio/*",
                policyEnabled = true,
            ),
        )
    }

    @Test
    fun blocksCdnPhotosFontsAndTelemetry() {
        val igPage = "https://www.instagram.com/someuser/"
        assertEquals(
            DataSaverAction.BLOCK_IMAGE_PLACEHOLDER,
            DataSaverPolicy.evaluate(
                url = "https://scontent-cdg4-1.cdninstagram.com/v/t51.2885-15/456789.jpg",
                isMainFrame = false,
                pageUrl = igPage,
                acceptHeader = "image/avif,image/webp,*/*",
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.BLOCK_EMPTY_MEDIA,
            DataSaverPolicy.evaluate(
                url = "https://static.cdninstagram.com/rsrc.php/v3/fonts/ig-sans.woff2",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.BLOCK_EMPTY_TRACKING,
            DataSaverPolicy.evaluate(
                url = "https://www.instagram.com/ajax/bz?__a=1",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.BLOCK_EMPTY_TRACKING,
            DataSaverPolicy.evaluate(
                url = "https://graph.instagram.com/logging_client_events",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = true,
            ),
        )
    }

    @Test
    fun preservesCoreCodeApiMainFrameAndLoginCaptcha() {
        val igPage = "https://www.instagram.com/someuser/"
        assertEquals(
            DataSaverAction.ALLOW,
            DataSaverPolicy.evaluate(
                url = "https://www.instagram.com/someuser/",
                isMainFrame = true,
                pageUrl = igPage,
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.ALLOW,
            DataSaverPolicy.evaluate(
                url = "https://static.cdninstagram.com/rsrc.php/v3/app.js",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.ALLOW,
            DataSaverPolicy.evaluate(
                url = "https://www.instagram.com/graphql/query/?doc_id=123",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.ALLOW,
            DataSaverPolicy.evaluate(
                url = "https://pr.social/api/v1/tasks",
                isMainFrame = false,
                pageUrl = "https://pr.social/tasks",
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.ALLOW,
            DataSaverPolicy.evaluate(
                url = "https://scontent.cdninstagram.com/v/t51.2885-15/captcha.jpg",
                isMainFrame = false,
                pageUrl = "https://www.instagram.com/challenge/",
                acceptHeader = "image/webp",
                policyEnabled = true,
            ),
        )
        assertEquals(
            DataSaverAction.ALLOW,
            DataSaverPolicy.evaluate(
                url = "https://scontent.cdninstagram.com/v/t51.2885-15/photo.jpg",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = false,
            ),
        )
        assertEquals(
            DataSaverAction.ALLOW,
            DataSaverPolicy.evaluate(
                url = "https://scontent.cdninstagram.com/v/t51.2885-15/photo.jpg",
                isMainFrame = false,
                pageUrl = igPage,
                policyEnabled = true,
                disableForWebView = true,
            ),
        )
    }

    @Test
    fun transparentPngPlaceholderHasValidPngSignature() {
        val bytes = DataSaverPolicy.TRANSPARENT_PNG_BYTES
        assertTrue(bytes.size > 24)
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals('P'.code.toByte(), bytes[1])
        assertEquals('N'.code.toByte(), bytes[2])
        assertEquals('G'.code.toByte(), bytes[3])
    }

    @Test
    fun bypassesDataSaverDuringInstagramSignupAndCaptchaButResumesOnTasks() {
        val signupPages = listOf(
            "https://www.instagram.com/accounts/emailsignup/",
            "https://www.instagram.com/accounts/emailsignup/?next=%2F",
            "https://www.instagram.com/accounts/registered/",
            "https://www.instagram.com/consent/?flow=ig_new_user",
            "https://www.instagram.com/challenge/?next=/",
            "https://www.fbsbx.com/captcha/recaptcha/iframe/",
            "https://www.google.com/recaptcha/api2/anchor?ar=1",
            "https://www.gstatic.com/recaptcha/releases/abc/styles.css",
            "https://newassets.hcaptcha.com/captcha/v1/demo/image.png",
            "https://client-api.arkoselabs.com/fc/gc/",
        )
        for (page in signupPages) {
            assertTrue("Expected signup/captcha bypass for $page", DataSaverPolicy.isLoginOrChallengeUrl(page))
            assertEquals(
                "Expected ALLOW for media on $page",
                DataSaverAction.ALLOW,
                DataSaverPolicy.evaluate(
                    url = "https://scontent.cdninstagram.com/v/t51.2885-15/asset.jpg",
                    isMainFrame = false,
                    pageUrl = page,
                    acceptHeader = "image/webp,*/*",
                    policyEnabled = true,
                ),
            )
            assertEquals(
                "Expected isNormalInstagramTaskPage == false for $page",
                false,
                DataSaverPolicy.isNormalInstagramTaskPage(page),
            )
        }

        val taskPages = listOf(
            "https://www.instagram.com/someuser/",
            "https://www.instagram.com/p/C8abc123/",
            "https://www.instagram.com/reel/D1xyz456/",
        )
        for (page in taskPages) {
            assertTrue("Expected isNormalInstagramTaskPage == true for $page", DataSaverPolicy.isNormalInstagramTaskPage(page))
            assertEquals(
                "Expected Data Saver active on $page",
                DataSaverAction.BLOCK_IMAGE_PLACEHOLDER,
                DataSaverPolicy.evaluate(
                    url = "https://scontent.cdninstagram.com/v/t51.2885-15/photo.jpg",
                    isMainFrame = false,
                    pageUrl = page,
                    acceptHeader = "image/webp,*/*",
                    policyEnabled = true,
                ),
            )
        }
    }
}
