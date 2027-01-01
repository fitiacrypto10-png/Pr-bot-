package com.example.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class DataSaverAction {
    ALLOW,
    BLOCK_EMPTY_MEDIA,
    BLOCK_IMAGE_PLACEHOLDER,
    BLOCK_EMPTY_TRACKING,
}

/**
 * Aggressive, zero-breakage Data Saver policy for PR.SOCIAL & Instagram automation.
 *
 * Cuts consumption from ~1–2 MB/s (HD auto-prefetched videos/reels, full-res grid photos,
 * webfonts, and telemetry beacons) down to lightweight HTML/JS/CSS/JSON API calls so 1 GB
 * lasts 5–6+ hours. Login, 2FA, CAPTCHA, and security challenge screens always stay intact.
 */
object DataSaverPolicy {
    @Volatile
    var enabled: Boolean = true

    val blockedRequestsCount = AtomicLong(0L)

    // Minimal valid 1x1 transparent PNG (67 bytes) so blocked <img> tags never trigger JS onerror retry loops.
    internal val TRANSPARENT_PNG_BYTES: ByteArray by lazy {
        Base64Compat.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
        )
    }

    private val EMPTY_BYTES = ByteArray(0)

    private val NO_CACHE_EMPTY_HEADERS = mapOf(
        "Cache-Control" to "public, max-age=86400",
        "Access-Control-Allow-Origin" to "*",
    )

    private val IMAGE_PLACEHOLDER_HEADERS = mapOf(
        "Cache-Control" to "public, max-age=86400",
        "Access-Control-Allow-Origin" to "*",
    )

    private val LOGIN_OR_CHALLENGE_RE = Regex(
        """/(?:accounts/(?:login|signup|emailsignup|registered|password|suspended|disabled|confirm|verify|onetap|birthday|username)|consent|privacy/checks|terms|legal|challenge|checkpoint|two_factor|security|captcha|recaptcha|hcaptcha|arkose|funcaptcha|turnstile|human_verification|verifycenter)(?:/|$|[?#])|(?:^|[./?&=-])(?:emailsignup|captcha|recaptcha|hcaptcha|arkose|funcaptcha|turnstile|secsdk|verifycenter|puzzle|integrity|attestation)(?:[./?&=-]|$)|(?:^|[./])(?:challenges\.cloudflare\.com|hcaptcha\.com|arkoselabs\.com|funcaptcha\.com|fbsbx\.com)(?:/|$|:)|(?:google\.com|recaptcha\.net|gstatic\.com)/recaptcha""",
        RegexOption.IGNORE_CASE,
    )

    private val IG_SIGNUP_OR_AUTH_PATH_RE = Regex(
        """^/(?:accounts|consent|privacy|terms|legal|web/fxcal|challenge|checkpoint|two_factor|suspended|disabled|captcha|security|verifycenter)(?:/|$|[?#])""",
        RegexOption.IGNORE_CASE,
    )

    private val IG_RESERVED_ROOT_PATHS = setOf(
        "accounts", "consent", "privacy", "terms", "legal", "challenge", "checkpoint",
        "two_factor", "suspended", "disabled", "captcha", "security", "verifycenter",
        "about", "help", "support", "emails", "download", "api", "graphql", "ajax",
    )

    private val TRACKING_RE = Regex(
        """logging_client_events|graph\.instagram\.com/logging|/ajax/bz\b|/ajax/bnzai\b|/api/v1/logging|/api/v1/analytics|/falco\b|/qpl\b|google-analytics\.com|googletagmanager\.com|doubleclick\.net|sentry\.io|connect\.facebook\.net/signals|facebook\.com/tr\b|/web/log\b|error_reporting""",
        RegexOption.IGNORE_CASE,
    )

    private val VIDEO_OR_AUDIO_EXT_RE = Regex(
        """\.(?:mp4|m4v|m4a|m4s|webm|ogv|ogg|mp3|wav|aac|flac|mov|avi|ts|m3u8|mpd)(?:$|[?#])""",
        RegexOption.IGNORE_CASE,
    )

    private val VIDEO_PATH_RE = Regex(
        """/o1/v/|/v/t50\.|/v/t16\.|/v/t2/|video_dashinit|[?&](?:bytestart|byteend)=""",
        RegexOption.IGNORE_CASE,
    )

    private val FONT_EXT_RE = Regex(
        """\.(?:woff2|woff|ttf|otf|eot)(?:$|[?#])""",
        RegexOption.IGNORE_CASE,
    )

    private val IMAGE_EXT_RE = Regex(
        """\.(?:jpe?g|png|webp|avif|heic|heif|gif|bmp)(?:$|[?#])""",
        RegexOption.IGNORE_CASE,
    )

    private val MEDIA_CDN_HOST_RE = Regex(
        """(?:^|\.)(?:scontent[^.]*\.)?(?:cdninstagram\.com|fbcdn\.net)$""",
        RegexOption.IGNORE_CASE,
    )

    private val STATIC_ASSET_HOST_RE = Regex(
        """(?:^|\.)static\.cdninstagram\.com$|(?:^|\.)static\.xx\.fbcdn\.net$""",
        RegexOption.IGNORE_CASE,
    )

    private val CORE_CODE_EXT_RE = Regex(
        """\.(?:js|mjs|cjs|css|json|xml|wasm|svg)(?:$|[?#])""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Lightweight JS guard preventing Instagram/PR.SOCIAL from auto-playing or pre-buffering
     * `<video>`/`<audio>` MSE streams. Does not touch buttons, forms, or DOM structure.
     */
    const val MEDIA_BLOCK_JS: String = """
        (function(){
          try {
            if (!window.__pbDataSaverInstalled) {
              window.__pbDataSaverInstalled = 1;
              if (typeof HTMLMediaElement !== 'undefined' && HTMLMediaElement.prototype) {
                HTMLMediaElement.prototype.play = function(){
                  try { this.preload = 'none'; this.pause(); } catch(e){}
                  return Promise.resolve();
                };
              }
            }
            var media = document.querySelectorAll('video, audio');
            for (var i = 0; i < media.length; i++) {
              try {
                media[i].preload = 'none';
                media[i].autoplay = false;
                if (typeof media[i].pause === 'function') media[i].pause();
                if (media[i].removeAttribute) {
                  media[i].removeAttribute('autoplay');
                  media[i].removeAttribute('src');
                }
              } catch(e){}
            }
            var imgs = document.querySelectorAll('img:not([loading])');
            for (var j = 0; j < imgs.length && j < 40; j++) {
              try { imgs[j].setAttribute('loading', 'lazy'); } catch(e){}
            }
          } catch(e){}
        })();
    """

    fun isLoginOrChallengeUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return LOGIN_OR_CHALLENGE_RE.containsMatchIn(rawUrl)
    }

    /**
     * Returns true only when [rawUrl] is a normal Instagram task/browsing page (profile, post,
     * reel, story, explore) and NOT an auth, signup, consent, challenge, or captcha flow.
     */
    fun isNormalInstagramTaskPage(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val lower = rawUrl.lowercase(Locale.US)
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
        val host = extractHost(lower)
        if (host != "instagram.com" && host != "www.instagram.com" && host != "m.instagram.com") {
            return false
        }
        if (isLoginOrChallengeUrl(lower)) return false
        val path = lower.substringAfter("://", "").substringAfter('/', "").let { "/$it" }
            .substringBefore('?')
            .substringBefore('#')
        if (path == "/" || path.isBlank()) return false
        if (IG_SIGNUP_OR_AUTH_PATH_RE.containsMatchIn(path)) return false
        val firstSegment = path.trim('/').substringBefore('/')
        if (firstSegment.isEmpty() || firstSegment in IG_RESERVED_ROOT_PATHS) return false
        return true
    }

    /**
     * Pure evaluation logic so unit tests can verify blocking rules without Android WebView.
     */
    fun evaluate(
        url: String?,
        isMainFrame: Boolean,
        pageUrl: String?,
        acceptHeader: String? = null,
        policyEnabled: Boolean = enabled,
        disableForWebView: Boolean = false,
    ): DataSaverAction {
        if (!policyEnabled || disableForWebView || isMainFrame || url.isNullOrBlank()) {
            return DataSaverAction.ALLOW
        }

        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            return DataSaverAction.ALLOW
        }

        // Always allow login, 2FA, checkpoint, and CAPTCHA assets so the user never gets stuck.
        if (isLoginOrChallengeUrl(pageUrl) || isLoginOrChallengeUrl(url)) {
            return DataSaverAction.ALLOW
        }

        // Extract host safely without requiring Android Uri in unit tests
        val host = extractHost(lower)

        // Block telemetry / analytics / logging beacons everywhere
        if (TRACKING_RE.containsMatchIn(lower)) {
            return DataSaverAction.BLOCK_EMPTY_TRACKING
        }

        // Always keep GraphQL / REST API data calls (except tracking caught above)
        if (lower.contains("/graphql") || lower.contains("/api/")) {
            return DataSaverAction.ALLOW
        }

        val acceptLower = acceptHeader?.lowercase(Locale.US).orEmpty()

        // 1. Block ALL video, reel, audio, DASH/HLS/MSE byte-range segments
        if (acceptLower.startsWith("video/") ||
            acceptLower.startsWith("audio/") ||
            VIDEO_OR_AUDIO_EXT_RE.containsMatchIn(lower) ||
            VIDEO_PATH_RE.containsMatchIn(lower)
        ) {
            return DataSaverAction.BLOCK_EMPTY_MEDIA
        }

        // 2. Always allow JS / CSS / SVG / JSON core bundles (needed for layout & click automation)
        if (CORE_CODE_EXT_RE.containsMatchIn(lower)) {
            return DataSaverAction.ALLOW
        }

        // 3. Block heavy webfonts (system fonts render instantaneously with zero bytes)
        if (FONT_EXT_RE.containsMatchIn(lower)) {
            return DataSaverAction.BLOCK_EMPTY_MEDIA
        }

        // 4. Block heavy CDN photos, avatars, post thumbnails & story media
        val isStaticHost = STATIC_ASSET_HOST_RE.containsMatchIn(host)
        if (!isStaticHost) {
            if (host.startsWith("scontent") ||
                host.contains(".fna.fbcdn.net") ||
                (MEDIA_CDN_HOST_RE.containsMatchIn(host) && (lower.contains("/v/t51.") || IMAGE_EXT_RE.containsMatchIn(lower)))
            ) {
                return DataSaverAction.BLOCK_IMAGE_PLACEHOLDER
            }
            if (acceptLower.startsWith("image/") || IMAGE_EXT_RE.containsMatchIn(lower)) {
                return DataSaverAction.BLOCK_IMAGE_PLACEHOLDER
            }
        } else if (acceptLower.startsWith("image/") && IMAGE_EXT_RE.containsMatchIn(lower)) {
            return DataSaverAction.BLOCK_IMAGE_PLACEHOLDER
        }

        return DataSaverAction.ALLOW
    }

    fun toWebResourceResponse(action: DataSaverAction): WebResourceResponse? {
        if (action == DataSaverAction.ALLOW) return null
        blockedRequestsCount.incrementAndGet()
        return when (action) {
            DataSaverAction.BLOCK_IMAGE_PLACEHOLDER -> WebResourceResponse(
                "image/png",
                null,
                200,
                "OK",
                IMAGE_PLACEHOLDER_HEADERS,
                ByteArrayInputStream(TRANSPARENT_PNG_BYTES),
            )
            DataSaverAction.BLOCK_EMPTY_MEDIA,
            DataSaverAction.BLOCK_EMPTY_TRACKING,
            -> WebResourceResponse(
                "text/plain",
                "utf-8",
                204,
                "No Content",
                NO_CACHE_EMPTY_HEADERS,
                ByteArrayInputStream(EMPTY_BYTES),
            )
            DataSaverAction.ALLOW -> null
        }
    }

    fun intercept(
        url: String?,
        isMainFrame: Boolean,
        pageUrl: String?,
        acceptHeader: String?,
        disableForWebView: Boolean,
    ): WebResourceResponse? {
        val action = evaluate(
            url = url,
            isMainFrame = isMainFrame,
            pageUrl = pageUrl,
            acceptHeader = acceptHeader,
            policyEnabled = enabled,
            disableForWebView = disableForWebView,
        )
        return toWebResourceResponse(action)
    }

    fun resetCounter() {
        blockedRequestsCount.set(0L)
    }

    private fun extractHost(lowerUrl: String): String {
        val afterScheme = lowerUrl.substringAfter("://", "")
        return afterScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
    }

    /** Unused helper retained if callers prefer Android Uri parsing. */
    @Suppress("unused")
    private fun safeHostFromUri(uri: Uri?): String = uri?.host?.lowercase(Locale.US).orEmpty()
}
