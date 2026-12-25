package com.example.data

import android.content.Context
import android.webkit.CookieManager
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

data class SavedCookieProfile(
    val id: String,
    val site: SiteTarget,
    val label: String,
    val cookieHeader: String,
    val cookieCount: Int,
    val savedAtMs: Long,
)

data class CookieApplyResult(
    val cookieCount: Int,
    val hasAuthCookie: Boolean,
    val normalizedHeader: String,
)

/**
 * Pure cookie parsing & normalization helpers supporting:
 * - Raw Cookie header ("sessionid=abc; ds_user_id=123")
 * - SiKuki / Cookie-Editor / EditThisCookie JSON arrays ([{name, value, ...}])
 * - JSON object ({cookies: [...]} or {"sessionid": "abc"})
 * - Netscape cookies.txt tab-separated lines
 */
object CookieCodec {
    private val META_ATTRIBUTE_NAMES = setOf(
        "path",
        "domain",
        "expires",
        "max-age",
        "secure",
        "httponly",
        "samesite",
        "priority",
        "partitioned",
        "version",
    )

    fun parseCookieInput(rawInput: String?): List<Pair<String, String>> {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) return emptyList()

        val collected = LinkedHashMap<String, String>()

        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val parsedJson = try {
                JSONTokener(trimmed).nextValue()
            } catch (_: Exception) {
                null
            }
            when (parsedJson) {
                is JSONArray -> collectFromJsonArray(parsedJson, collected)
                is JSONObject -> collectFromJsonObject(parsedJson, collected)
            }
            if (collected.isNotEmpty()) {
                return collected.entries.map { it.key to it.value }
            }
        }

        // Handle multi-line Netscape cookies.txt or HTTP headers / semicolon strings
        val lines = trimmed.lines()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            // Netscape format: domain \t flag \t path \t secure \t expiration \t name \t value
            if (line.contains('\t')) {
                val cols = line.split('\t')
                if (cols.size >= 7) {
                    val name = cols[5].trim()
                    val value = cols.subList(6, cols.size).joinToString("\t").trim()
                    putIfValidCookie(collected, name, value)
                    continue
                }
            }

            val withoutHeaderPrefix = if (line.startsWith("cookie:", ignoreCase = true)) {
                line.substringAfter(':').trim()
            } else {
                line
            }

            val segments = withoutHeaderPrefix.split(';')
            for (segment in segments) {
                val eqIdx = segment.indexOf('=')
                if (eqIdx <= 0) continue
                val name = segment.substring(0, eqIdx).trim()
                val value = segment.substring(eqIdx + 1).trim()
                putIfValidCookie(collected, name, value)
            }
        }

        return collected.entries.map { it.key to it.value }
    }

    private fun collectFromJsonArray(array: JSONArray, out: MutableMap<String, String>) {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name", "").ifBlank { item.optString("Name", "") }.trim()
            val value = item.optString("value", "").ifBlank { item.optString("Value", "") }.trim()
            putIfValidCookie(out, name, value)
        }
    }

    private fun collectFromJsonObject(obj: JSONObject, out: MutableMap<String, String>) {
        val nested = obj.optJSONArray("cookies")
        if (nested != null) {
            collectFromJsonArray(nested, out)
            if (out.isNotEmpty()) return
        }
        val singleName = obj.optString("name", "").trim()
        val singleValue = obj.optString("value", "").trim()
        if (singleName.isNotEmpty() && obj.has("value")) {
            putIfValidCookie(out, singleName, singleValue)
            return
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            if (v is String || v is Number || v is Boolean) {
                putIfValidCookie(out, k.trim(), v.toString().trim())
            }
        }
    }

    private fun putIfValidCookie(out: MutableMap<String, String>, rawName: String, rawValue: String) {
        if (rawName.isEmpty() || rawValue.isEmpty()) return
        if (rawName.lowercase() in META_ATTRIBUTE_NAMES) return
        if (rawName.any { it.isWhitespace() || it == ';' || it == '=' || it == '\r' || it == '\n' }) return
        val cleanValue = rawValue.replace("\r", "").replace("\n", "")
        if (cleanValue.isEmpty()) return
        out[rawName] = cleanValue
    }

    fun buildCookieHeader(pairs: List<Pair<String, String>>): String =
        pairs.joinToString("; ") { "${it.first}=${it.second}" }

    fun extractSuggestedAccountLabel(site: SiteTarget, pairs: List<Pair<String, String>>): String {
        val map = pairs.associate { it.first.lowercase() to it.second }
        return when (site) {
            SiteTarget.INSTAGRAM -> {
                val id = map["ds_user_id"]?.takeIf { it.isNotBlank() }
                if (id != null) "IG #$id" else "Compte Instagram"
            }
            SiteTarget.TIKTOK -> {
                val id = map["uid_tt"]?.takeIf { it.isNotBlank() }
                if (id != null) "TikTok #${id.take(8)}" else "Compte TikTok"
            }
            SiteTarget.PR_SOCIAL -> "Compte PR.SOCIAL"
        }
    }

    fun targetOriginsForSite(site: SiteTarget): List<String> = when (site) {
        SiteTarget.PR_SOCIAL -> listOf("https://pr.social", "https://www.pr.social")
        SiteTarget.INSTAGRAM -> listOf(
            "https://www.instagram.com",
            "https://instagram.com",
            "https://i.instagram.com",
        )
        SiteTarget.TIKTOK -> listOf(
            "https://www.tiktok.com",
            "https://tiktok.com",
            "https://m.tiktok.com",
        )
    }
}

class CookieAccountStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<List<SavedCookieProfile>> = _profiles.asStateFlow()

    fun saveProfile(
        site: SiteTarget,
        requestedLabel: String,
        rawCookieInput: String,
    ): Result<SavedCookieProfile> {
        val pairs = CookieCodec.parseCookieInput(rawCookieInput)
        if (pairs.isEmpty()) {
            return Result.failure(IllegalArgumentException("Aucun cookie valide trouvé dans le texte collé."))
        }
        val normalizedHeader = CookieCodec.buildCookieHeader(pairs)
        val cleanLabel = requestedLabel.trim().ifEmpty {
            CookieCodec.extractSuggestedAccountLabel(site, pairs)
        }
        val now = System.currentTimeMillis()
        val current = _profiles.value.toMutableList()
        val existingIdx = current.indexOfFirst {
            it.site == site && it.label.equals(cleanLabel, ignoreCase = true)
        }
        val saved = if (existingIdx >= 0) {
            current[existingIdx].copy(
                cookieHeader = normalizedHeader,
                cookieCount = pairs.size,
                savedAtMs = now,
            ).also { current[existingIdx] = it }
        } else {
            SavedCookieProfile(
                id = UUID.randomUUID().toString(),
                site = site,
                label = cleanLabel,
                cookieHeader = normalizedHeader,
                cookieCount = pairs.size,
                savedAtMs = now,
            ).also { current.add(0, it) }
        }
        persistProfiles(current)
        return Result.success(saved)
    }

    fun deleteProfile(id: String) {
        val updated = _profiles.value.filterNot { it.id == id }
        persistProfiles(updated)
    }

    fun exportLiveCookies(site: SiteTarget): Result<Pair<String, Int>> {
        return try {
            val cm = CookieManager.getInstance()
            val merged = LinkedHashMap<String, String>()
            for (origin in CookieCodec.targetOriginsForSite(site)) {
                val raw = cm.getCookie(origin)
                for ((name, value) in CookieCodec.parseCookieInput(raw)) {
                    merged[name] = value
                }
            }
            if (merged.isEmpty()) {
                Result.failure(IllegalStateException("Aucun cookie actif trouvé pour ${site.displayName}."))
            } else {
                val header = CookieCodec.buildCookieHeader(merged.entries.map { it.key to it.value })
                Result.success(header to merged.size)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun applyCookiesToWebView(
        site: SiteTarget,
        rawCookieInput: String,
    ): Result<CookieApplyResult> {
        val pairs = CookieCodec.parseCookieInput(rawCookieInput)
        if (pairs.isEmpty()) {
            return Result.failure(IllegalArgumentException("Format de cookie invalide ou vide."))
        }
        val normalizedHeader = CookieCodec.buildCookieHeader(pairs)
        return try {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            val origins = CookieCodec.targetOriginsForSite(site)
            val rootDomain = ".${site.primaryDomain}"

            // Clear only the switched site's previous cookies without affecting the other 2 networks
            for (origin in origins) {
                val existing = cm.getCookie(origin)
                for ((oldName, _) in CookieCodec.parseCookieInput(existing)) {
                    cm.setCookie(
                        origin,
                        "$oldName=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/",
                    )
                    cm.setCookie(
                        origin,
                        "$oldName=; Domain=$rootDomain; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/",
                    )
                }
            }

            // Inject every parsed cookie cleanly onto official HTTPS origins & base domain
            for (origin in origins) {
                for ((name, value) in pairs) {
                    cm.setCookie(origin, "$name=$value; Path=/; Secure")
                    cm.setCookie(origin, "$name=$value; Domain=$rootDomain; Path=/; Secure")
                }
            }
            cm.flush()

            val hasAuthCookie = DomainWhitelist.detectSessionFromCookies(site, normalizedHeader)
            Result.success(
                CookieApplyResult(
                    cookieCount = pairs.size,
                    hasAuthCookie = hasAuthCookie,
                    normalizedHeader = normalizedHeader,
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun loadProfiles(): List<SavedCookieProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val siteName = o.optString("site", "")
                    val site = SiteTarget.entries.firstOrNull { it.name == siteName } ?: continue
                    val id = o.optString("id", "").ifBlank { continue }
                    val label = o.optString("label", "").ifBlank { site.displayName }
                    val header = o.optString("cookieHeader", "").ifBlank { continue }
                    val count = o.optInt("cookieCount", CookieCodec.parseCookieInput(header).size)
                    val savedAtMs = o.optLong("savedAtMs", 0L)
                    add(
                        SavedCookieProfile(
                            id = id,
                            site = site,
                            label = label,
                            cookieHeader = header,
                            cookieCount = count,
                            savedAtMs = savedAtMs,
                        )
                    )
                }
            }.sortedByDescending { it.savedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistProfiles(list: List<SavedCookieProfile>) {
        val sorted = list.sortedByDescending { it.savedAtMs }.take(MAX_PROFILES)
        val arr = JSONArray()
        for (p in sorted) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("site", p.site.name)
                    put("label", p.label)
                    put("cookieHeader", p.cookieHeader)
                    put("cookieCount", p.cookieCount)
                    put("savedAtMs", p.savedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
        _profiles.value = sorted
    }

    companion object {
        private const val PREFS_NAME = "pr_sry_cookie_vault"
        private const val KEY_PROFILES = "saved_profiles_v1"
        private const val MAX_PROFILES = 25
    }
}
