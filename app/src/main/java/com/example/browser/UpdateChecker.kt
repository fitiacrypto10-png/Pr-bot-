package com.example.browser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class UpdateAnnouncement(
    val versionCode: Int,
    val versionName: String,
    val title: String,
    val message: String,
    val changelog: List<String> = emptyList(),
    val downloadUrl: String,
    val mandatory: Boolean = false,
    val publishedAt: String = "",
    val paused: Boolean = false,
    val excludedVersionCodes: Set<Int> = emptySet(),
) {
    /** Stable key identifying this specific announcement version + download URL. */
    val key: String
        get() = "$versionCode|${downloadUrl.trim()}"
}

/**
 * Fetches optional update announcements from a GitHub-hosted JSON file (raw.githubusercontent.com
 * or standard github.com/blob URL, automatically normalized) pointing to a MediaFire HTTPS link.
 */
object UpdateChecker {
    /**
     * Leave blank until the creator pins their GitHub raw update.json URL.
     * The creator can also configure it directly inside the Admin Scripts area.
     */
    const val DEFAULT_FEED_URL =
        "https://raw.githubusercontent.com/fitiacrypto10-png/Pr-bot-/main/app/update.json"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val GITHUB_BLOB_RE = Regex(
        """^https://github\.com/([^/]+)/([^/]+)/blob/([^/]+)/(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    fun isSafeHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        if (trimmed.any { it.isWhitespace() }) return false
        val afterScheme = trimmed.substring("https://".length)
        val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        return host.contains('.') && host.length >= 4
    }

    /**
     * Accepts either a direct raw.githubusercontent.com URL, a GitHub Gist raw URL,
     * or a standard github.com/<owner>/<repo>/blob/<branch>/<path> URL and converts
     * the blob URL into raw.githubusercontent.com automatically.
     */
    fun normalizeGithubFeedUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (!isSafeHttpsUrl(trimmed)) return ""
        val match = GITHUB_BLOB_RE.matchEntire(trimmed)
        return if (match != null) {
            val (owner, repo, branch, path) = match.destructured
            "https://raw.githubusercontent.com/$owner/$repo/$branch/$path"
        } else {
            trimmed
        }
    }

    fun parseAnnouncement(rawJson: String?): UpdateAnnouncement? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(rawJson)
            val downloadUrl = obj.optString("downloadUrl", "")
                .ifBlank { obj.optString("url", "") }
                .trim()
            if (!isSafeHttpsUrl(downloadUrl)) return null

            val versionCode = obj.optInt("versionCode", 0)
            val versionName = obj.optString("versionName", "")
                .ifBlank { if (versionCode > 0) "v$versionCode" else "Nouvelle version" }
                .trim()
            val title = obj.optString("title", "Nouvelle mise à jour disponible").trim()
                .ifBlank { "Nouvelle mise à jour disponible" }
            val message = obj.optString("message", "").trim()
            val mandatory = obj.optBoolean("mandatory", false)
            val publishedAt = obj.optString("publishedAt", "").trim()
            val paused = obj.optBoolean("paused", false)

            val changelogList = mutableListOf<String>()
            val notesArray = obj.optJSONArray("changelog")
            if (notesArray != null) {
                for (i in 0 until notesArray.length().coerceAtMost(20)) {
                    val line = notesArray.optString(i, "").trim()
                    if (line.isNotEmpty()) changelogList.add(line)
                }
            }

            val excludedVersionCodes = mutableSetOf<Int>()
            val excludedArray = obj.optJSONArray("excludedVersionCodes")
            if (excludedArray != null) {
                for (i in 0 until excludedArray.length().coerceAtMost(50)) {
                    val code = excludedArray.optInt(i, 0)
                    if (code > 0) excludedVersionCodes.add(code)
                }
            }

            UpdateAnnouncement(
                versionCode = versionCode,
                versionName = versionName,
                title = title,
                message = message,
                changelog = changelogList,
                downloadUrl = downloadUrl,
                mandatory = mandatory,
                publishedAt = publishedAt,
                paused = paused,
                excludedVersionCodes = excludedVersionCodes,
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Triggers strictly when GitHub announces a higher versionCode than the installed app
     * and the update feed is not paused.
     */
    fun isUpdateAvailable(
        announcement: UpdateAnnouncement,
        currentVersionCode: Int,
        dismissedKey: String,
        @Suppress("UNUSED_PARAMETER") lastSeenUrl: String = "",
    ): Boolean {
        if (announcement.paused) return false
        if (announcement.mandatory) return false
        if (!isSafeHttpsUrl(announcement.downloadUrl)) return false
        if (announcement.versionCode <= 0) return false
        if (currentVersionCode in announcement.excludedVersionCodes) return false
        if (announcement.versionCode <= currentVersionCode) return false
        return announcement.key != dismissedKey
    }

    suspend fun fetchAnnouncement(rawFeedUrl: String): Result<UpdateAnnouncement> =
        withContext(Dispatchers.IO) {
            val normalized = normalizeGithubFeedUrl(rawFeedUrl)
            if (normalized.isEmpty()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Lien GitHub HTTPS invalide."),
                )
            }
            try {
                val request = Request.Builder()
                    .url(normalized)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/json, text/plain")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("HTTP ${response.code} lors de la vérification."),
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    val parsed = parseAnnouncement(body)
                        ?: return@withContext Result.failure(
                            IllegalStateException("Format JSON de mise à jour invalide ou lien MediaFire manquant."),
                        )
                    Result.success(parsed)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
