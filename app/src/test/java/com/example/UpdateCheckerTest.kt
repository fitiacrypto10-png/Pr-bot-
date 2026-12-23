package com.example

import com.example.browser.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateCheckerTest {

    @Test
    fun normalizesGithubBlobUrlToRawAndRejectsUnsafeSchemes() {
        assertEquals(
            "https://raw.githubusercontent.com/hikary/pr-sry/main/update.json",
            UpdateChecker.normalizeGithubFeedUrl(
                "https://github.com/hikary/pr-sry/blob/main/update.json"
            ),
        )
        assertEquals(
            "https://raw.githubusercontent.com/hikary/pr-sry/main/update.json",
            UpdateChecker.normalizeGithubFeedUrl(
                "https://raw.githubusercontent.com/hikary/pr-sry/main/update.json"
            ),
        )
        assertEquals("", UpdateChecker.normalizeGithubFeedUrl("http://github.com/a/b/blob/main/u.json"))
        assertEquals("", UpdateChecker.normalizeGithubFeedUrl("javascript:alert(1)"))
        assertEquals("", UpdateChecker.normalizeGithubFeedUrl(""))
    }

    @Test
    fun parsesValidAnnouncementAndRejectsInvalidDownloadUrl() {
        val validJson = """
            {
              "versionCode": 2,
              "versionName": "1.1",
              "title": "Mise à jour 1.1",
              "message": "Corrections et rapidité.",
              "changelog": ["Anti-ban amélioré", "Éco Data"],
              "downloadUrl": "https://www.mediafire.com/file/abc123/PR-SRY.apk/file",
              "mandatory": false,
              "publishedAt": "2026-12-23"
            }
        """.trimIndent()
        val parsed = UpdateChecker.parseAnnouncement(validJson)
        assertNotNull(parsed)
        assertEquals(2, parsed?.versionCode)
        assertEquals("1.1", parsed?.versionName)
        assertEquals("Mise à jour 1.1", parsed?.title)
        assertEquals(2, parsed?.changelog?.size)
        assertEquals("https://www.mediafire.com/file/abc123/PR-SRY.apk/file", parsed?.downloadUrl)

        val unsafeJson = """{"versionCode":3,"downloadUrl":"http://evil.example/a.apk"}"""
        assertNull(UpdateChecker.parseAnnouncement(unsafeJson))
    }

    @Test
    fun detectsNewVersionOrChangedMediafireLinkAndRespectsDismissal() {
        val ann = UpdateChecker.parseAnnouncement(
            """
            {
              "versionCode": 1,
              "versionName": "1.0.1",
              "title": "Nouveau lien",
              "downloadUrl": "https://www.mediafire.com/file/newlink/PR-SRY.apk/file",
              "mandatory": false
            }
            """.trimIndent()
        )!!

        // New link triggers announcement even when versionCode equals current versionCode
        assertTrue(
            UpdateChecker.isUpdateAvailable(
                announcement = ann,
                currentVersionCode = 1,
                dismissedKey = "",
                lastSeenUrl = "https://www.mediafire.com/file/oldlink/PR-SRY.apk/file",
            )
        )

        // Same dismissed key hides optional announcement
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                announcement = ann,
                currentVersionCode = 1,
                dismissedKey = ann.key,
                lastSeenUrl = ann.downloadUrl,
            )
        )

        // Mandatory update still shows even if previously dismissed
        val mandatory = ann.copy(mandatory = true)
        assertTrue(
            UpdateChecker.isUpdateAvailable(
                announcement = mandatory,
                currentVersionCode = 1,
                dismissedKey = mandatory.key,
                lastSeenUrl = mandatory.downloadUrl,
            )
        )
    }
}
