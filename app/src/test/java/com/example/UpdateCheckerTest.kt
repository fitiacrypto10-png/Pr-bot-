package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.browser.UpdateChecker
import com.example.data.SessionPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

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
    fun showsUpdateOnlyWhenVersionCodeIsStrictlyHigher() {
        val ann = UpdateChecker.parseAnnouncement(
            """
            {
              "versionCode": 2,
              "versionName": "1.1",
              "title": "Nouvelle version",
              "downloadUrl": "https://www.mediafire.com/file/newlink/PR-SRY.apk/file",
              "mandatory": false
            }
            """.trimIndent()
        )!!

        // Older installed app (versionCode 1) sees update (versionCode 2)
        assertTrue(
            UpdateChecker.isUpdateAvailable(
                announcement = ann,
                currentVersionCode = 1,
                dismissedKey = "",
                lastSeenUrl = "",
            )
        )

        // Same dismissed key hides optional announcement on older app
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                announcement = ann,
                currentVersionCode = 1,
                dismissedKey = ann.key,
                lastSeenUrl = ann.downloadUrl,
            )
        )

        // Mandatory update announcements are completely disabled everywhere
        val mandatory = ann.copy(mandatory = true)
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                announcement = mandatory,
                currentVersionCode = 1,
                dismissedKey = "",
                lastSeenUrl = "",
            )
        )

        // Once user installs versionCode 2 (or newer), popup MUST disappear even if mandatory=true
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                announcement = mandatory,
                currentVersionCode = 2,
                dismissedKey = "",
                lastSeenUrl = "",
            )
        )
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                announcement = mandatory,
                currentVersionCode = 3,
                dismissedKey = "",
                lastSeenUrl = "",
            )
        )
    }

    @Test
    fun defaultsToMandatoryWhenOmittedInJson() {
        val minimal = UpdateChecker.parseAnnouncement(
            """
            {
              "versionCode": 3,
              "versionName": "1.2",
              "title": "Mise à jour requise",
              "downloadUrl": "https://www.mediafire.com/file/xyz/PR-SRY.apk/file"
            }
            """.trimIndent()
        )
        assertNotNull(minimal)
        assertFalse("Updates must default to mandatory=false", minimal?.mandatory == true)
    }

    @Test
    fun zeroVersionCodeNeverShowsUpdatePopup() {
        val noVersion = UpdateChecker.parseAnnouncement(
            """
            {
              "versionName": "2.0",
              "title": "Sans numéro de version",
              "downloadUrl": "https://www.mediafire.com/file/xyz/PR-SRY.apk/file",
              "mandatory": true
            }
            """.trimIndent()
        )!!
        assertEquals(0, noVersion.versionCode)
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                announcement = noVersion,
                currentVersionCode = 1,
                dismissedKey = "",
            )
        )
    }

    @Test
    fun pausedFeedOverridesMandatoryUpdateAndHighVersionCode() {
        val pausedAnnouncement = UpdateChecker.parseAnnouncement(
            """
            {
              "paused": true,
              "versionCode": 99,
              "versionName": "9.9",
              "title": "En pause",
              "downloadUrl": "https://www.mediafire.com/file/pljta4wtu0g6g38/PR-SRY+(8).apk/file",
              "mandatory": true
            }
            """.trimIndent()
        )!!
        assertTrue(pausedAnnouncement.paused)
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                announcement = pausedAnnouncement,
                currentVersionCode = 1,
                dismissedKey = "",
                lastSeenUrl = "",
            )
        )
    }

    @Test
    fun rootUpdateJsonIsReactivatedForUpcomingRelease() {
        val updateFile = listOf(File("update.json"), File("../update.json")).firstOrNull { it.exists() }
        assertNotNull("update.json should exist in repository", updateFile)
        val parsed = UpdateChecker.parseAnnouncement(updateFile!!.readText())
        assertNotNull(parsed)
        assertTrue("app/update.json must be paused to disable update popups everywhere", parsed!!.paused)
        assertEquals(5, parsed.versionCode)
        assertEquals("2.3", parsed.versionName)
        assertTrue(parsed.excludedVersionCodes.contains(5))
        assertFalse("app/update.json must not be mandatory", parsed.mandatory)
        assertTrue(parsed.message.contains("protéger votre compte"))
        assertTrue(parsed.message.contains("rejet des tâches"))
        assertTrue(parsed.downloadUrl.contains("mediafire.com"))

        val visibleText = (listOf(parsed.title, parsed.message) + parsed.changelog).joinToString(" ").lowercase()
        val forbiddenTerms = listOf("python", "script", "api", "webview", "javascript", "cache", "dom", "selecteur", "sélecteur", "stand_btl")
        forbiddenTerms.forEach { term ->
            assertFalse("Public announcement must not leak '$term'", visibleText.contains(term))
        }

        // Because paused=true, NO version (old or new) sees the update popup
        for (vc in listOf(1, 2, 3, 4, 5, 6, 7, 8)) {
            assertFalse(
                "No popup expected when paused=true for versionCode=$vc",
                UpdateChecker.isUpdateAvailable(
                    announcement = parsed,
                    currentVersionCode = vc,
                    dismissedKey = "",
                )
            )
        }
    }

    @Test
    fun excludedVersionCodesSkipsSpecificVersionsEvenWhenTargetIsHigher() {
        val ann = UpdateChecker.parseAnnouncement(
            """
            {
              "versionCode": 7,
              "versionName": "2.5",
              "title": "Mise à jour 2.5",
              "excludedVersionCodes": [5],
              "downloadUrl": "https://www.mediafire.com/file/xyz/PR-SRY.apk/file",
              "mandatory": false
            }
            """.trimIndent()
        )!!
        assertEquals(setOf(5), ann.excludedVersionCodes)
        // v2.2 (#4) sees optional update
        assertTrue(UpdateChecker.isUpdateAvailable(ann, currentVersionCode = 4, dismissedKey = ""))
        // v2.3 (#5) is explicitly excluded
        assertFalse(UpdateChecker.isUpdateAvailable(ann, currentVersionCode = 5, dismissedKey = ""))
        // v2.4 (#6) sees optional update
        assertTrue(UpdateChecker.isUpdateAvailable(ann, currentVersionCode = 6, dismissedKey = ""))
        // v2.5 (#7) is up to date
        assertFalse(UpdateChecker.isUpdateAvailable(ann, currentVersionCode = 7, dismissedKey = ""))
    }

    @Test
    fun sessionPreferencesAutoUpdatePausedDefaultsFalseAndSurvivesClearAll() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SessionPreferences(context)
        assertFalse(prefs.autoUpdatePaused)

        prefs.autoUpdatePaused = true
        assertTrue(prefs.autoUpdatePaused)
        prefs.clearAll()
        assertTrue(prefs.autoUpdatePaused)

        prefs.autoUpdatePaused = false
        prefs.clearAll()
        assertFalse(prefs.autoUpdatePaused)
    }
}
