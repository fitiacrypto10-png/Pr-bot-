package com.example.data

import android.content.Context
import android.webkit.CookieManager
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

enum class BrowserSlot(
    val id: String,
    val webViewProfileName: String?,
    val displayName: String,
    val shortLabel: String,
    val isTemporary: Boolean,
) {
    PRINCIPAL(
        id = "PRINCIPAL",
        webViewProfileName = null,
        displayName = "Compte Principal (Accueil)",
        shortLabel = "Principal",
        isTemporary = false,
    ),
    MULTI_1(
        id = "MULTI_1",
        webViewProfileName = "pr_sry_multi_1",
        displayName = "Navigateur 1 (Temporaire)",
        shortLabel = "Navigateur 1",
        isTemporary = true,
    ),
    MULTI_2(
        id = "MULTI_2",
        webViewProfileName = "pr_sry_multi_2",
        displayName = "Navigateur 2 (Temporaire)",
        shortLabel = "Navigateur 2",
        isTemporary = true,
    );

    companion object {
        val multiSlots: List<BrowserSlot> = listOf(MULTI_1, MULTI_2)

        fun fromId(raw: String?): BrowserSlot =
            entries.firstOrNull { it.id == raw } ?: PRINCIPAL
    }
}

data class BrowserSlotStatus(
    val slot: BrowserSlot,
    val isPrConnected: Boolean = false,
    val isIgConnected: Boolean = false,
    val prSessionExpired: Boolean = false,
    val igSessionExpired: Boolean = false,
    val prCookieCount: Int = 0,
    val igCookieCount: Int = 0,
    val updatedAtMs: Long = 0L,
) {
    val isReady: Boolean
        get() = isPrConnected && isIgConnected && !prSessionExpired && !igSessionExpired

    val hasAnyData: Boolean
        get() = isPrConnected || isIgConnected || prSessionExpired || igSessionExpired
}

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
                val uid = map["uid_tt"]?.takeIf { it.isNotBlank() }
                if (uid != null) "TikTok #${uid.take(6)}" else "Compte TikTok"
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
        )
    }
}

class CookieAccountStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<List<SavedCookieProfile>> = _profiles.asStateFlow()

    fun isMultiProfileSupported(): Boolean = try {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    } catch (_: Throwable) {
        false
    }

    fun resolveCookieManager(slot: BrowserSlot = BrowserSlot.PRINCIPAL): CookieManager? {
        val profileName = slot.webViewProfileName
        if (profileName != null) {
            if (!isMultiProfileSupported()) {
                // STRICT ISOLATION: never silently fall back to Principal's default CookieManager.
                return null
            }
            return try {
                ProfileStore.getInstance().getOrCreateProfile(profileName).cookieManager
            } catch (_: Throwable) {
                null
            }
        }
        return try {
            CookieManager.getInstance()
        } catch (_: Throwable) {
            null
        }
    }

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

    fun exportLiveCookies(
        site: SiteTarget,
        slot: BrowserSlot = BrowserSlot.PRINCIPAL,
    ): Result<Pair<String, Int>> {
        return try {
            val cm = resolveCookieManager(slot)
                ?: return Result.failure(IllegalStateException("CookieManager indisponible."))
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
        slot: BrowserSlot = BrowserSlot.PRINCIPAL,
    ): Result<CookieApplyResult> {
        val pairs = CookieCodec.parseCookieInput(rawCookieInput)
        if (pairs.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    if (site == SiteTarget.PR_SOCIAL) {
                        "Collez un cookie de session PR.SOCIAL valide (pas de mot de passe)."
                    } else {
                        "Format de cookie invalide ou vide."
                    }
                )
            )
        }
        val normalizedHeader = CookieCodec.buildCookieHeader(pairs)
        return try {
            val cm = resolveCookieManager(slot)
                ?: return Result.failure(IllegalStateException("CookieManager indisponible."))
            injectCookiesIntoManager(cm, site, pairs)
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

    /**
     * Applies a session cookie into one of the isolated temporary multi-browsers
     * (MULTI_1 or MULTI_2), keeping its PR.SOCIAL & Instagram data strictly separate
     * from Principal and from the other multi-browser.
     */
    fun applyCookiesToMultiSlot(
        slot: BrowserSlot,
        site: SiteTarget,
        rawCookieInput: String,
        sessionPrefs: SessionPreferences,
        injectLiveWebView: Boolean,
    ): Result<CookieApplyResult> {
        require(slot.isTemporary) { "Utilisez un navigateur multi-compte (Navigateur 1 ou 2)." }
        val pairs = CookieCodec.parseCookieInput(rawCookieInput)
        if (pairs.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    if (site == SiteTarget.PR_SOCIAL) {
                        "Cookie de session PR.SOCIAL requis (format cookie ou JSON SiKuki, sans email ni mot de passe)."
                    } else {
                        "Cookie Instagram invalide ou vide."
                    }
                )
            )
        }
        val normalizedHeader = CookieCodec.buildCookieHeader(pairs)
        when (site) {
            SiteTarget.PR_SOCIAL -> sessionPrefs.setMultiSlotPrCookie(slot.id, normalizedHeader)
            SiteTarget.INSTAGRAM -> sessionPrefs.setMultiSlotIgCookie(slot.id, normalizedHeader)
            SiteTarget.TIKTOK -> Unit
        }
        if (isMultiProfileSupported() || injectLiveWebView) {
            val cm = resolveCookieManager(slot)
            if (cm != null) {
                try {
                    injectCookiesIntoManager(cm, site, pairs)
                } catch (_: Throwable) {
                    // Saved in prefs and will be restored when activating slot
                }
            }
        }
        val hasAuth = DomainWhitelist.detectSessionFromCookies(site, normalizedHeader)
        return Result.success(
            CookieApplyResult(
                cookieCount = pairs.size,
                hasAuthCookie = hasAuth,
                normalizedHeader = normalizedHeader,
            )
        )
    }

    /**
     * Re-applies both saved temporary cookies for a multi-browser slot into its CookieManager.
     * On devices without Chromium MULTI_PROFILE, first snapshots the previous slot's live cookies
     * and swaps the shared CookieManager cleanly.
     */
    fun activateSlotCookies(
        fromSlot: BrowserSlot,
        toSlot: BrowserSlot,
        sessionPrefs: SessionPreferences,
    ) {
        if (isMultiProfileSupported()) {
            if (toSlot.isTemporary) {
                val cm = resolveCookieManager(toSlot) ?: return
                ensureSlotCookiesPresent(cm, SiteTarget.PR_SOCIAL, sessionPrefs.getMultiSlotPrCookie(toSlot.id))
                ensureSlotCookiesPresent(cm, SiteTarget.INSTAGRAM, sessionPrefs.getMultiSlotIgCookie(toSlot.id))
            }
            return
        }

        // Snapshot fallback for older WebView providers without MULTI_PROFILE
        if (fromSlot == toSlot) return
        val cm = try { CookieManager.getInstance() } catch (_: Throwable) { null } ?: return
        SiteTarget.entries.forEach { site ->
            val currentLive = exportLiveHeaderOrNull(cm, site)
            if (fromSlot.isTemporary) {
                val savedHeader = when (site) {
                    SiteTarget.PR_SOCIAL -> sessionPrefs.getMultiSlotPrCookie(fromSlot.id)
                    SiteTarget.INSTAGRAM -> sessionPrefs.getMultiSlotIgCookie(fromSlot.id)
                    SiteTarget.TIKTOK -> ""
                }
                if (!currentLive.isNullOrBlank() && savedHeader.isNotBlank()) {
                    when (site) {
                        SiteTarget.PR_SOCIAL -> sessionPrefs.setMultiSlotPrCookie(fromSlot.id, currentLive)
                        SiteTarget.INSTAGRAM -> sessionPrefs.setMultiSlotIgCookie(fromSlot.id, currentLive)
                        SiteTarget.TIKTOK -> Unit
                    }
                }
            } else {
                sessionPrefs.setFallbackSnapshotCookie(fromSlot.id, site.name, currentLive.orEmpty())
            }
            clearSiteCookies(cm, site)
            val targetHeader = if (toSlot.isTemporary) {
                when (site) {
                    SiteTarget.PR_SOCIAL -> sessionPrefs.getMultiSlotPrCookie(toSlot.id)
                    SiteTarget.INSTAGRAM -> sessionPrefs.getMultiSlotIgCookie(toSlot.id)
                    SiteTarget.TIKTOK -> ""
                }
            } else {
                sessionPrefs.getFallbackSnapshotCookie(toSlot.id, site.name)
            }
            val parsed = CookieCodec.parseCookieInput(targetHeader)
            if (parsed.isNotEmpty()) {
                injectCookiesIntoManager(cm, site, parsed)
            }
        }
    }

    fun clearMultiSlotData(
        slot: BrowserSlot,
        sessionPrefs: SessionPreferences,
        alsoWipeDefaultIfActive: Boolean = false,
    ) {
        sessionPrefs.clearMultiSlot(slot.id)
        val profileName = slot.webViewProfileName
        if (profileName != null && isMultiProfileSupported()) {
            try {
                val cm = ProfileStore.getInstance().getProfile(profileName)?.cookieManager
                if (cm != null) {
                    SiteTarget.entries.forEach { clearSiteCookies(cm, it) }
                    cm.removeAllCookies {
                        try { cm.flush() } catch (_: Throwable) {}
                    }
                }
            } catch (_: Throwable) {
                // Safe best-effort wipe
            }
        } else if (alsoWipeDefaultIfActive) {
            try {
                val cm = CookieManager.getInstance()
                SiteTarget.entries.forEach { clearSiteCookies(cm, it) }
            } catch (_: Throwable) {
            }
        }
    }

    fun buildSlotStatus(
        slot: BrowserSlot,
        sessionPrefs: SessionPreferences,
    ): BrowserSlotStatus {
        if (slot == BrowserSlot.PRINCIPAL) {
            val cm = resolveCookieManager(BrowserSlot.PRINCIPAL)
            val prLive = exportLiveHeaderOrNull(cm, SiteTarget.PR_SOCIAL)
            val igLive = exportLiveHeaderOrNull(cm, SiteTarget.INSTAGRAM)
            val prPairs = CookieCodec.parseCookieInput(prLive)
            val igPairs = CookieCodec.parseCookieInput(igLive)
            val isPr = sessionPrefs.prSocialConfirmed ||
                DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prLive)
            val isIg = sessionPrefs.instagramConfirmed ||
                DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igLive)
            return BrowserSlotStatus(
                slot = slot,
                isPrConnected = isPr,
                isIgConnected = isIg,
                prCookieCount = prPairs.size,
                igCookieCount = igPairs.size,
            )
        }

        val prSaved = sessionPrefs.getMultiSlotPrCookie(slot.id)
        val igSaved = sessionPrefs.getMultiSlotIgCookie(slot.id)
        val prPairs = CookieCodec.parseCookieInput(prSaved)
        val igPairs = CookieCodec.parseCookieInput(igSaved)

        val isolatedCm = if (isMultiProfileSupported()) resolveCookieManager(slot) else null
        val prLive = exportLiveHeaderOrNull(isolatedCm, SiteTarget.PR_SOCIAL)
        val igLive = exportLiveHeaderOrNull(isolatedCm, SiteTarget.INSTAGRAM)
        val prLivePairs = CookieCodec.parseCookieInput(prLive)
        val igLivePairs = CookieCodec.parseCookieInput(igLive)
        val prLiveAuth = DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prLive)
        val igLiveAuth = DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igLive)

        val isPr = prPairs.isNotEmpty() || prLiveAuth
        val isIg = igPairs.isNotEmpty() || igLiveAuth
        return BrowserSlotStatus(
            slot = slot,
            isPrConnected = isPr,
            isIgConnected = isIg,
            prSessionExpired = isPr && sessionPrefs.isMultiSlotPrExpired(slot.id),
            igSessionExpired = isIg && sessionPrefs.isMultiSlotIgExpired(slot.id),
            prCookieCount = if (prLivePairs.isNotEmpty()) prLivePairs.size else prPairs.size,
            igCookieCount = if (igLivePairs.isNotEmpty()) igLivePairs.size else igPairs.size,
            updatedAtMs = sessionPrefs.getMultiSlotUpdatedAt(slot.id),
        )
    }

    /**
     * Detects a normal (non-cookie-paste) WebView login inside an isolated temporary slot's
     * ProfileStore and snapshots the resulting session cookies for that slot only.
     * Never falls back to Principal's CookieManager.
     */
    fun syncLiveSlotSessionIfDetected(
        slot: BrowserSlot,
        site: SiteTarget,
        sessionPrefs: SessionPreferences,
    ): Boolean {
        if (!slot.isTemporary || !isMultiProfileSupported()) return false
        val cm = resolveCookieManager(slot) ?: return false
        val live = exportLiveHeaderOrNull(cm, site) ?: return false
        if (!DomainWhitelist.detectSessionFromCookies(site, live)) return false
        when (site) {
            SiteTarget.PR_SOCIAL -> sessionPrefs.setMultiSlotPrCookie(slot.id, live)
            SiteTarget.INSTAGRAM -> sessionPrefs.setMultiSlotIgCookie(slot.id, live)
            SiteTarget.TIKTOK -> return false
        }
        return true
    }

    fun buildAllSlotStatuses(sessionPrefs: SessionPreferences): Map<BrowserSlot, BrowserSlotStatus> =
        BrowserSlot.entries.associateWith { buildSlotStatus(it, sessionPrefs) }

    fun snapshotPrincipalCookies(sessionPrefs: SessionPreferences) {
        val cm = resolveCookieManager(BrowserSlot.PRINCIPAL) ?: return
        SiteTarget.entries.forEach { site ->
            val live = exportLiveHeaderOrNull(cm, site)
            if (!live.isNullOrBlank()) {
                sessionPrefs.setFallbackSnapshotCookie(BrowserSlot.PRINCIPAL.id, site.name, live)
            }
        }
    }

    fun resolveSlotCookieHeader(
        slot: BrowserSlot,
        site: SiteTarget,
        sessionPrefs: SessionPreferences,
    ): String {
        if (slot.isTemporary) {
            val saved = when (site) {
                SiteTarget.PR_SOCIAL -> sessionPrefs.getMultiSlotPrCookie(slot.id)
                SiteTarget.INSTAGRAM -> sessionPrefs.getMultiSlotIgCookie(slot.id)
                SiteTarget.TIKTOK -> ""
            }
            if (isMultiProfileSupported()) {
                val live = exportLiveHeaderOrNull(resolveCookieManager(slot), site)
                if (!live.isNullOrBlank()) return live
            }
            return saved
        }
        val activeSlot = BrowserSlot.fromId(sessionPrefs.activeBrowserSlotId)
        if (isMultiProfileSupported() || activeSlot == BrowserSlot.PRINCIPAL) {
            val live = exportLiveHeaderOrNull(resolveCookieManager(BrowserSlot.PRINCIPAL), site)
            if (!live.isNullOrBlank()) {
                sessionPrefs.setFallbackSnapshotCookie(BrowserSlot.PRINCIPAL.id, site.name, live)
                return live
            }
        }
        return sessionPrefs.getFallbackSnapshotCookie(BrowserSlot.PRINCIPAL.id, site.name)
    }

    fun persistSlotUpdatedCookie(
        slot: BrowserSlot,
        site: SiteTarget,
        updatedCookie: String,
        sessionPrefs: SessionPreferences,
    ) {
        if (updatedCookie.isBlank()) return
        if (slot.isTemporary) {
            when (site) {
                SiteTarget.PR_SOCIAL -> sessionPrefs.setMultiSlotPrCookie(slot.id, updatedCookie)
                SiteTarget.INSTAGRAM -> sessionPrefs.setMultiSlotIgCookie(slot.id, updatedCookie)
                SiteTarget.TIKTOK -> Unit
            }
        } else {
            sessionPrefs.setFallbackSnapshotCookie(BrowserSlot.PRINCIPAL.id, site.name, updatedCookie)
        }
        val activeSlot = BrowserSlot.fromId(sessionPrefs.activeBrowserSlotId)
        if (isMultiProfileSupported() || activeSlot == slot) {
            syncCookiesIntoLiveManager(slot, site, updatedCookie)
        }
    }

    /**
     * Additive cookie sync from HTTP responses back into live CookieManager so WebView DOM
     * and Python HTTP workers share the exact same fresh session/CSRF tokens.
     */
    fun syncCookiesIntoLiveManager(
        slot: BrowserSlot,
        site: SiteTarget,
        updatedCookieHeader: String,
    ) {
        val pairs = CookieCodec.parseCookieInput(updatedCookieHeader)
        if (pairs.isEmpty()) return
        try {
            val cm = resolveCookieManager(slot) ?: return
            cm.setAcceptCookie(true)
            val origins = CookieCodec.targetOriginsForSite(site)
            val rootDomain = ".${site.primaryDomain}"
            for (origin in origins) {
                for ((name, value) in pairs) {
                    cm.setCookie(origin, "$name=$value; Path=/; Secure")
                    cm.setCookie(origin, "$name=$value; Domain=$rootDomain; Path=/; Secure")
                }
            }
            cm.flush()
        } catch (_: Throwable) {
            // Safe no-op in headless/JVM test environments
        }
    }

    fun hasLiveSessionCookies(slot: BrowserSlot, site: SiteTarget): Boolean {
        val cm = resolveCookieManager(slot) ?: return false
        val header = exportLiveHeaderOrNull(cm, site) ?: return false
        return DomainWhitelist.detectSessionFromCookies(site, header)
    }

    /**
     * Injects cookies strictly into the Principal WebView CookieManager for a single site.
     * Used exclusively for TikTok direct cookie login while keeping Multi-compte locked.
     */
    fun applyPrincipalSiteCookies(
        site: SiteTarget,
        rawCookieInput: String,
        requireAuthCookie: Boolean = true,
    ): Result<CookieApplyResult> {
        val pairs = CookieCodec.parseCookieInput(rawCookieInput)
        if (pairs.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    "Aucun cookie valide détecté. Collez l'en-tête Cookie (ex: sessionid=...; sid_tt=...) ou un export JSON."
                )
            )
        }
        val normalizedHeader = CookieCodec.buildCookieHeader(pairs)
        val hasAuth = DomainWhitelist.detectSessionFromCookies(site, normalizedHeader)
        if (requireAuthCookie && !hasAuth) {
            return Result.failure(
                IllegalArgumentException(
                    "Cookie de session ${site.displayName} introuvable (sessionid, sessionid_ss ou sid_tt requis)."
                )
            )
        }
        val cm = resolveCookieManager(BrowserSlot.PRINCIPAL)
            ?: return Result.failure(IllegalStateException("CookieManager indisponible."))
        return try {
            injectCookiesIntoManager(cm, site, pairs)
            Result.success(
                CookieApplyResult(
                    cookieCount = pairs.size,
                    hasAuthCookie = hasAuth,
                    normalizedHeader = normalizedHeader,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun ensureSlotCookiesPresent(cm: CookieManager, site: SiteTarget, rawHeader: String) {
        if (rawHeader.isBlank()) return
        val existing = exportLiveHeaderOrNull(cm, site)
        if (!existing.isNullOrBlank()) return
        val pairs = CookieCodec.parseCookieInput(rawHeader)
        if (pairs.isNotEmpty()) {
            injectCookiesIntoManager(cm, site, pairs)
        }
    }

    private fun exportLiveHeaderOrNull(cm: CookieManager?, site: SiteTarget): String? {
        if (cm == null) return null
        return try {
            val merged = LinkedHashMap<String, String>()
            for (origin in CookieCodec.targetOriginsForSite(site)) {
                val raw = cm.getCookie(origin)
                for ((name, value) in CookieCodec.parseCookieInput(raw)) {
                    merged[name] = value
                }
            }
            if (merged.isEmpty()) null
            else CookieCodec.buildCookieHeader(merged.entries.map { it.key to it.value })
        } catch (_: Throwable) {
            null
        }
    }

    private fun clearSiteCookies(cm: CookieManager, site: SiteTarget) {
        val origins = CookieCodec.targetOriginsForSite(site)
        val rootDomain = ".${site.primaryDomain}"
        for (origin in origins) {
            val existing = try { cm.getCookie(origin) } catch (_: Throwable) { null }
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
        try { cm.flush() } catch (_: Throwable) {}
    }

    private fun injectCookiesIntoManager(
        cm: CookieManager,
        site: SiteTarget,
        pairs: List<Pair<String, String>>,
    ) {
        cm.setAcceptCookie(true)
        val origins = CookieCodec.targetOriginsForSite(site)
        val rootDomain = ".${site.primaryDomain}"

        // Clear only this site's previous cookies inside this CookieManager
        clearSiteCookies(cm, site)

        for (origin in origins) {
            for ((name, value) in pairs) {
                cm.setCookie(origin, "$name=$value; Path=/; Secure")
                cm.setCookie(origin, "$name=$value; Domain=$rootDomain; Path=/; Secure")
            }
        }
        try { cm.flush() } catch (_: Throwable) {}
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
