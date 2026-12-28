package com.example.domain

import java.net.URI

enum class SiteTarget(
    val displayName: String,
    val primaryDomain: String,
    val homeUrl: String,
    val loginUrl: String,
) {
    PR_SOCIAL(
        displayName = "PR.SOCIAL",
        primaryDomain = "pr.social",
        homeUrl = "https://pr.social/tasks",
        loginUrl = "https://pr.social/login",
    ),
    INSTAGRAM(
        displayName = "Instagram",
        primaryDomain = "instagram.com",
        homeUrl = "https://www.instagram.com/",
        loginUrl = "https://www.instagram.com/",
    ),
    TIKTOK(
        displayName = "TikTok",
        primaryDomain = "tiktok.com",
        homeUrl = "https://www.tiktok.com/",
        loginUrl = "https://www.tiktok.com/login",
    ),
}

enum class ScriptTarget(val storageKey: String, val displayLabel: String) {
    PR_SOCIAL("PR_SOCIAL", "PR.SOCIAL"),
    INSTAGRAM("INSTAGRAM", "Instagram"),
    TIKTOK("TIKTOK", "TikTok"),
    BOTH("BOTH", "Tous");

    fun matches(site: SiteTarget): Boolean = when (this) {
        BOTH -> true
        PR_SOCIAL -> site == SiteTarget.PR_SOCIAL
        INSTAGRAM -> site == SiteTarget.INSTAGRAM
        TIKTOK -> site == SiteTarget.TIKTOK
    }

    companion object {
        fun fromKey(key: String): ScriptTarget =
            entries.firstOrNull { it.storageKey == key } ?: BOTH
    }
}

data class ValidationResult(
    val isAllowed: Boolean,
    val host: String,
    val matchedSite: SiteTarget? = null,
    val reason: String = "",
)

/**
 * Strict navigation guard ensuring top-level WebView pages can ONLY load
 * HTTPS URLs belonging to pr.social, instagram.com, or tiktok.com (and their official subdomains).
 */
object DomainWhitelist {
    private val allowedDomains: Map<String, SiteTarget> = mapOf(
        "pr.social" to SiteTarget.PR_SOCIAL,
        "instagram.com" to SiteTarget.INSTAGRAM,
        "tiktok.com" to SiteTarget.TIKTOK,
    )

    val allowedDomainList: List<String> = allowedDomains.keys.toList()

    fun validateUrl(rawUrl: String?): ValidationResult {
        if (rawUrl.isNullOrBlank()) {
            return ValidationResult(false, "vide", reason = "URL vide")
        }
        val trimmed = rawUrl.trim()
        val parsed = try {
            URI(trimmed)
        } catch (_: Exception) {
            return ValidationResult(false, trimmed.take(40), reason = "URL invalide")
        }

        val scheme = parsed.scheme?.lowercase()
        if (scheme != "https") {
            return ValidationResult(
                isAllowed = false,
                host = if (scheme != null) "$scheme://" else trimmed.take(30),
                reason = "Protocole non autorisé (HTTPS requis)",
            )
        }

        // Prevent userinfo spoofing like https://pr.social@evil.com/
        if (!parsed.rawUserInfo.isNullOrEmpty()) {
            return ValidationResult(
                isAllowed = false,
                host = parsed.host ?: "inconnu",
                reason = "URL suspecte bloquée",
            )
        }

        val normalizedHost = parsed.host?.lowercase()?.trimEnd('.')
        if (normalizedHost.isNullOrBlank()) {
            return ValidationResult(false, "inconnu", reason = "Hôte manquant")
        }

        for ((domain, site) in allowedDomains) {
            if (normalizedHost == domain || normalizedHost.endsWith(".$domain")) {
                return ValidationResult(
                    isAllowed = true,
                    host = normalizedHost,
                    matchedSite = site,
                )
            }
        }

        return ValidationResult(
            isAllowed = false,
            host = normalizedHost,
            reason = "Domaine hors liste blanche",
        )
    }

    fun isSiteUrl(url: String?, site: SiteTarget): Boolean {
        val result = validateUrl(url)
        return result.isAllowed && result.matchedSite == site
    }

    private val tiktokGoogleOAuthHosts: Set<String> = setOf(
        "accounts.google.com",
        "consent.google.com",
        "accounts.youtube.com",
    )

    private val tiktokGoogleChallengePathRegex = Regex(
        """^/(?:signin|o/oauth2|ServiceLogin|CheckCookie|verification|challenge|interstitial|AddSession|AccountChooser|Logout|v3/signin|signinoptions)(?:/|$|\?)""",
        RegexOption.IGNORE_CASE,
    )

    private val tiktokFacebookBlockedPathRegex = Regex(
        """^/(?:watch|reel|reels|video|videos|groups|marketplace|gaming|messages|notifications|friends|stories|events|pages|profile\.php|home\.php|feed|search|bookmarks|memories|saved|ads|business|help)(?:/|$|\?)""",
        RegexOption.IGNORE_CASE,
    )

    private val tiktokFacebookAuthPathRegex = Regex(
        """^/(?:login|dialog/oauth|v\d+(?:\.\d+)?/dialog/oauth|oauth|x/oauth|checkpoint|two_step_verification|two_factor|consent|privacy/consent|cookie|confirm|recover|device-based|auth|oidc|fxauth|si/login|login\.php|reauth|common/referer_frame\.php|r\.php|confirmemail\.php)(?:/|$|\?)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Strictly scoped OAuth login allowlist for TikTok account sign-in ONLY.
     * Permits HTTPS Facebook & Google authentication/consent pages so users can log into
     * their TikTok account without unlocking general browsing on Facebook or Google.
     */
    fun isAllowedTikTokOAuthUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        val parsed = try {
            URI(trimmed)
        } catch (_: Exception) {
            return false
        }
        if (parsed.scheme?.lowercase() != "https") return false
        if (!parsed.rawUserInfo.isNullOrEmpty()) return false
        val host = parsed.host?.lowercase()?.trimEnd('.') ?: return false
        val path = parsed.rawPath?.takeIf { it.isNotBlank() } ?: "/"

        // Google OAuth / Sign-In hosts ONLY (blocks google.com/search, gmail, youtube/watch, etc.)
        if (host in tiktokGoogleOAuthHosts) {
            return true
        }
        if (host == "myaccount.google.com" && tiktokGoogleChallengePathRegex.containsMatchIn(path)) {
            return true
        }

        // Facebook OAuth / Login / 2FA paths ONLY (blocks feed, watch, reels, marketplace, profile, etc.)
        val isFacebookHost = host == "facebook.com" ||
            host == "www.facebook.com" ||
            host == "m.facebook.com" ||
            host == "web.facebook.com" ||
            host == "mbasic.facebook.com" ||
            host == "l.facebook.com"
        if (isFacebookHost) {
            if (tiktokFacebookBlockedPathRegex.containsMatchIn(path)) return false
            return tiktokFacebookAuthPathRegex.containsMatchIn(path)
        }

        return false
    }

    /**
     * Checks Instagram or PR.SOCIAL cookies from CookieManager to detect an active session
     * without ever touching or storing passwords.
     */
    fun detectSessionFromCookies(site: SiteTarget, cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        val pairs = cookieHeader.split(";")
            .mapNotNull { entry ->
                val idx = entry.indexOf('=')
                if (idx <= 0) null
                else entry.substring(0, idx).trim().lowercase() to entry.substring(idx + 1).trim()
            }
            .filter { it.second.isNotBlank() }
            .toMap()

        return when (site) {
            SiteTarget.INSTAGRAM -> {
                pairs.containsKey("ds_user_id") || pairs.containsKey("sessionid")
            }
            SiteTarget.TIKTOK -> {
                pairs.containsKey("sessionid") ||
                    pairs.containsKey("sessionid_ss") ||
                    pairs.containsKey("sid_tt") ||
                    pairs.containsKey("uid_tt") ||
                    pairs.containsKey("uid_tt_ss")
            }
            SiteTarget.PR_SOCIAL -> {
                pairs.keys.any { key ->
                    key.contains("session") ||
                        key.contains("token") ||
                        key.contains("auth") ||
                        key == "phpsessid" ||
                        key == "laravel_session" ||
                        key == "remember_web" ||
                        key == "uid"
                }
            }
        }
    }

    /**
     * Heuristic to avoid counting a landing/login page redirect as logged in on PR.SOCIAL.
     */
    fun looksLikeLoginPath(url: String?): Boolean {
        val lower = url?.lowercase() ?: return true
        return lower.contains("/login") ||
            lower.contains("/signin") ||
            lower.contains("/sign-in") ||
            lower.contains("/accounts/login") ||
            lower.contains("/register") ||
            lower.contains("/signup")
    }
}
