package com.example.browser

import com.example.domain.DomainWhitelist
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.math.BigInteger
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class PrTaskItem(
    val id: String,
    val kind: String, // "follow" | "like" | "other"
    val platform: String, // "instagram" | "other"
    val targetUrl: String,
    val reward: Double? = null,
    val status: String = "",
)

data class PrStatsSnapshot(
    val balance: Double? = null,
    val inProgress: Int? = null,
    val verifying: Int? = null,
    val rejected: Int? = null,
    val validated: Int? = null,
    val todayGain: Double? = null,
    val todayCount: Int? = null,
    val paidTotal: Double? = null,
    val lastHourCount: Int? = null,
)

sealed interface PrTasksFetchResult {
    data class Success(
        val tasks: List<PrTaskItem>,
        val stats: PrStatsSnapshot? = null,
        val pauseHint: String? = null,
        val pauseSeconds: Int? = null,
        val pausePlatform: String = "generic",
        val updatedPrCookie: String,
    ) : PrTasksFetchResult

    data class SessionExpired(val reason: String) : PrTasksFetchResult
    data class RateLimited(val waitSeconds: Int, val reason: String) : PrTasksFetchResult
    data class NetworkError(val message: String) : PrTasksFetchResult
}

sealed interface PrStartResult {
    data class Started(
        val taskUrl: String? = null,
        val updatedPrCookie: String,
    ) : PrStartResult

    data class Unavailable(val reason: String) : PrStartResult
    data class RateLimited(val waitSeconds: Int, val reason: String) : PrStartResult
    data class SessionExpired(val reason: String) : PrStartResult
    data class Failed(val reason: String) : PrStartResult
}

sealed interface PrCheckResult {
    data class Verified(
        val message: String,
        val updatedPrCookie: String,
    ) : PrCheckResult

    data class TooFast(
        val waitSeconds: Int,
        val message: String,
        val updatedPrCookie: String,
    ) : PrCheckResult

    data class FollowReviewLock(
        val message: String,
        val updatedPrCookie: String,
    ) : PrCheckResult

    data class TargetUnavailable(val reason: String) : PrCheckResult
    data class RateLimited(val waitSeconds: Int, val reason: String) : PrCheckResult
    data class SessionExpired(val reason: String) : PrCheckResult
    data class NotCompleted(val reason: String, val updatedPrCookie: String) : PrCheckResult
}

sealed interface IgActionResult {
    data class Success(
        val alreadyDone: Boolean = false,
        val detail: String,
        val updatedIgCookie: String,
    ) : IgActionResult

    data class ShieldTriggered(
        val blockKind: String,
        val detail: String,
        val retryAfterSeconds: Int? = null,
    ) : IgActionResult

    data class SessionExpired(val reason: String) : IgActionResult
    data class Unavailable(val reason: String) : IgActionResult
    data class Failed(val reason: String) : IgActionResult
}

/**
 * Pure HTTP/JSON automation engine (ported from Python JSON logic) that runs
 * completely headless without Chromium WebViews so 3 separated accounts run concurrently on 6 GB RAM.
 * Strictly enforces DomainWhitelist HTTPS checks (pr.social & instagram.com only).
 */
class PythonApiClient(
    private val httpClient: OkHttpClient = defaultClient(),
) {
    fun fetchPrTasks(prCookieHeader: String): PrTasksFetchResult {
        if (prCookieHeader.isBlank()) {
            return PrTasksFetchResult.SessionExpired("Cookie de session PR.SOCIAL vide")
        }

        // 1) Try ultra-lightweight JSON endpoint first (minimal RAM & data usage)
        val jsonUrl = "https://pr.social/api/cabinet/tasks?platform=instagram"
        val jsonOutcome = executeGet(
            url = jsonUrl,
            cookieHeader = prCookieHeader,
            accept = "application/json, text/plain, */*",
            referer = "https://pr.social/tasks",
            isXmlHttp = true,
        )

        var workingCookie = jsonOutcome.updatedCookie.ifBlank { prCookieHeader }
        if (jsonOutcome.sessionExpired) {
            return PrTasksFetchResult.SessionExpired(jsonOutcome.error ?: "Session PR.SOCIAL expirée")
        }
        if (jsonOutcome.statusCode == 429) {
            return PrTasksFetchResult.RateLimited(
                waitSeconds = jsonOutcome.retryAfterSeconds ?: 45,
                reason = "PR.SOCIAL HTTP 429",
            )
        }
        if (jsonOutcome.isSuccess && jsonOutcome.body.trimStart().startsWith("{")) {
            val parsed = parsePrPayload(
                jsonText = jsonOutcome.body,
                rawHtml = null,
                updatedCookie = workingCookie,
            )
            if (parsed != null) return parsed
        }

        // 2) Fallback to PR.SOCIAL /tasks page HTML and extract embedded <script id="cab-data"> JSON
        val htmlOutcome = executeGet(
            url = "https://pr.social/tasks?platform=instagram",
            cookieHeader = workingCookie,
            accept = "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
            referer = "https://pr.social/dashboard",
            isXmlHttp = false,
        )
        workingCookie = htmlOutcome.updatedCookie.ifBlank { workingCookie }
        if (htmlOutcome.sessionExpired) {
            return PrTasksFetchResult.SessionExpired(htmlOutcome.error ?: "Session PR.SOCIAL expirée")
        }
        if (htmlOutcome.statusCode == 429) {
            return PrTasksFetchResult.RateLimited(
                waitSeconds = htmlOutcome.retryAfterSeconds ?: 45,
                reason = "PR.SOCIAL HTTP 429",
            )
        }
        if (!htmlOutcome.isSuccess) {
            return PrTasksFetchResult.NetworkError(htmlOutcome.error ?: "HTTP ${htmlOutcome.statusCode}")
        }

        val cabObj = extractCabDataJson(htmlOutcome.body)
        if (cabObj == null) {
            if (looksLikePrLoginHtml(htmlOutcome.body, htmlOutcome.finalUrl)) {
                return PrTasksFetchResult.SessionExpired("Redirection vers la page de connexion PR.SOCIAL")
            }
            return PrTasksFetchResult.NetworkError("Données cab-data absentes sur /tasks")
        }

        return parsePrJsonObject(
            root = cabObj,
            rawHtml = htmlOutcome.body,
            updatedCookie = workingCookie,
        )
    }

    fun fetchPrSummaryStats(prCookieHeader: String): Pair<PrStatsSnapshot?, Boolean> {
        if (prCookieHeader.isBlank()) return null to true
        val outcome = executeGet(
            url = "https://pr.social/my-tasks",
            cookieHeader = prCookieHeader,
            accept = "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
            referer = "https://pr.social/tasks",
            isXmlHttp = false,
        )
        if (outcome.sessionExpired) return null to true
        if (!outcome.isSuccess) return null to false
        val cabObj = extractCabDataJson(outcome.body) ?: return null to false
        return extractStatsFromCab(cabObj) to false
    }

    fun startPrTask(taskId: String, prCookieHeader: String): PrStartResult {
        val cleanId = taskId.trim()
        if (cleanId.isEmpty()) return PrStartResult.Failed("ID tâche manquant")
        val url = "https://pr.social/api/cabinet/tasks/$cleanId/start"
        val outcome = executePostJson(
            url = url,
            cookieHeader = prCookieHeader,
            jsonBody = "{}",
            referer = "https://pr.social/tasks",
            origin = "https://pr.social",
        )
        val workingCookie = outcome.updatedCookie.ifBlank { prCookieHeader }
        if (outcome.sessionExpired) {
            return PrStartResult.SessionExpired(outcome.error ?: "Session PR.SOCIAL expirée")
        }
        if (outcome.statusCode == 429) {
            return PrStartResult.RateLimited(outcome.retryAfterSeconds ?: 45, "PR.SOCIAL HTTP 429")
        }
        if (outcome.statusCode == 404 || outcome.statusCode == 410) {
            return PrStartResult.Unavailable("Tâche expirée (HTTP ${outcome.statusCode})")
        }
        val bodyObj = parseJsonObjectSafe(outcome.body)
        val taskUrl = extractUrlFromJson(bodyObj)
        val okFlag = bodyObj?.optBoolean("ok", outcome.isSuccess) ?: outcome.isSuccess
        val errMsg = extractJsonMessage(bodyObj)
        if (!okFlag && errMsg.isNotBlank()) {
            val lower = errMsg.lowercase()
            return when {
                lower.contains("unavail") || lower.contains("expir") || lower.contains("complet") ->
                    PrStartResult.Unavailable(errMsg)
                lower.contains("already") || lower.contains("started") || lower.contains("in_progress") ->
                    PrStartResult.Started(taskUrl = taskUrl, updatedPrCookie = workingCookie)
                else -> PrStartResult.Failed(errMsg)
            }
        }
        return if (outcome.isSuccess) {
            PrStartResult.Started(taskUrl = taskUrl, updatedPrCookie = workingCookie)
        } else {
            PrStartResult.Failed(errMsg.ifBlank { "HTTP ${outcome.statusCode}" })
        }
    }

    fun checkPrTask(taskId: String, prCookieHeader: String): PrCheckResult {
        val cleanId = taskId.trim()
        if (cleanId.isEmpty()) return PrCheckResult.NotCompleted("ID tâche manquant", prCookieHeader)
        val url = "https://pr.social/api/cabinet/tasks/$cleanId/api-check"
        val outcome = executePostJson(
            url = url,
            cookieHeader = prCookieHeader,
            jsonBody = "{}",
            referer = "https://pr.social/tasks",
            origin = "https://pr.social",
        )
        val workingCookie = outcome.updatedCookie.ifBlank { prCookieHeader }
        if (outcome.sessionExpired) {
            return PrCheckResult.SessionExpired(outcome.error ?: "Session PR.SOCIAL expirée")
        }
        if (outcome.statusCode == 429) {
            return PrCheckResult.RateLimited(outcome.retryAfterSeconds ?: 45, "PR.SOCIAL HTTP 429")
        }

        val obj = parseJsonObjectSafe(outcome.body)
        val ok = obj?.optBoolean("ok", false) == true || obj?.optBoolean("verified", false) == true
        val msg = extractJsonMessage(obj)
        val lower = msg.lowercase()
        val code = obj?.optString("code", "")?.lowercase().orEmpty()
        val waitSecs = obj?.optInt("wait_seconds", 0)
            ?.takeIf { it > 0 }
            ?: obj?.optInt("retry_after", 0)?.takeIf { it > 0 }
            ?: 0

        if (ok) {
            return PrCheckResult.Verified(
                message = msg.ifBlank { "Tâche validée" },
                updatedPrCookie = workingCookie,
            )
        }
        if (lower.contains("follows are currently being checked") ||
            lower.contains("being checked") ||
            code.contains("follow_review")
        ) {
            return PrCheckResult.FollowReviewLock(
                message = msg.ifBlank { "Vérification des abonnements en cours" },
                updatedPrCookie = workingCookie,
            )
        }
        if (code == "too_fast" || waitSecs > 0 || lower.contains("too fast") || lower.contains("trop vite")) {
            return PrCheckResult.TooFast(
                waitSeconds = waitSecs.coerceIn(2, 20),
                message = msg.ifBlank { "Validation trop rapide" },
                updatedPrCookie = workingCookie,
            )
        }
        if (lower.contains("unavailable") || lower.contains("not found") || lower.contains("introuvable") ||
            lower.contains("private") || lower.contains("deleted") || outcome.statusCode == 404
        ) {
            return PrCheckResult.TargetUnavailable(msg.ifBlank { "Cible indisponible" })
        }
        return PrCheckResult.NotCompleted(
            reason = msg.ifBlank { "Validation non confirmée (HTTP ${outcome.statusCode})" },
            updatedPrCookie = workingCookie,
        )
    }

    fun cancelPrTask(taskId: String, prCookieHeader: String) {
        val cleanId = taskId.trim()
        if (cleanId.isEmpty() || prCookieHeader.isBlank()) return
        executePostJson(
            url = "https://pr.social/api/cabinet/tasks/$cleanId/cancel",
            cookieHeader = prCookieHeader,
            jsonBody = "{}",
            referer = "https://pr.social/tasks",
            origin = "https://pr.social",
        )
    }

    fun executeIgFollow(targetUrl: String, igCookieHeader: String): IgActionResult {
        if (igCookieHeader.isBlank()) {
            return IgActionResult.SessionExpired("Cookie Instagram manquant")
        }
        val username = extractUsernameFromUrl(targetUrl)
            ?: return IgActionResult.Unavailable("Nom d'utilisateur Instagram introuvable")

        val encodedUser = URLEncoder.encode(username, "UTF-8")
        val infoUrl = "https://www.instagram.com/api/v1/users/web_profile_info/?username=$encodedUser"
        val infoOutcome = executeIgGet(infoUrl, igCookieHeader, referer = "https://www.instagram.com/$encodedUser/")
        val workingCookie = infoOutcome.updatedCookie.ifBlank { igCookieHeader }

        checkIgErrorOutcome(infoOutcome)?.let { return it }

        val infoJson = parseJsonObjectSafe(infoOutcome.body)
        val userObj = infoJson?.optJSONObject("data")?.optJSONObject("user")
            ?: infoJson?.optJSONObject("user")

        if (userObj == null) {
            val msg = extractJsonMessage(infoJson).lowercase()
            return when {
                infoOutcome.statusCode == 404 || msg.contains("not found") ->
                    IgActionResult.Unavailable("Profil @$username introuvable")
                msg.contains("login") || infoOutcome.sessionExpired ->
                    IgActionResult.SessionExpired("Session Instagram expirée")
                else -> IgActionResult.Failed("Profil @$username illisible (${infoOutcome.statusCode})")
            }
        }

        val userId = userObj.optString("id", "").ifBlank { userObj.optString("pk", "") }.trim()
        if (userId.isEmpty()) {
            return IgActionResult.Unavailable("ID utilisateur @$username vide")
        }
        val alreadyFollowing = userObj.optBoolean("followed_by_viewer", false) ||
            userObj.optBoolean("requested_by_viewer", false)
        if (alreadyFollowing) {
            return IgActionResult.Success(
                alreadyDone = true,
                detail = "Déjà abonné à @$username",
                updatedIgCookie = workingCookie,
            )
        }

        val followUrl = "https://www.instagram.com/api/v1/friendships/create/$userId/"
        val followBody = FormBody.Builder()
            .add("container_module", "profile")
            .add("nav_chain", "PolarisProfilePostsTabRoot:profilePage:1:via_cold_start")
            .add("user_id", userId)
            .build()

        val followOutcome = executeIgPostForm(
            url = followUrl,
            cookieHeader = workingCookie,
            formBody = followBody,
            referer = "https://www.instagram.com/$encodedUser/",
        )
        val finalCookie = followOutcome.updatedCookie.ifBlank { workingCookie }
        checkIgErrorOutcome(followOutcome)?.let { return it }

        val resObj = parseJsonObjectSafe(followOutcome.body)
        val fs = resObj?.optJSONObject("friendship_status")
        val ok = resObj?.optString("status", "") == "ok" ||
            fs?.optBoolean("following", false) == true ||
            fs?.optBoolean("outgoing_request", false) == true
        return if (ok) {
            IgActionResult.Success(
                alreadyDone = false,
                detail = "Abonné à @$username",
                updatedIgCookie = finalCookie,
            )
        } else {
            val msg = extractJsonMessage(resObj)
            IgActionResult.Failed(msg.ifBlank { "Follow refusé HTTP ${followOutcome.statusCode}" })
        }
    }

    fun executeIgLike(targetUrl: String, igCookieHeader: String): IgActionResult {
        if (igCookieHeader.isBlank()) {
            return IgActionResult.SessionExpired("Cookie Instagram manquant")
        }
        var workingCookie = igCookieHeader
        val mediaId = resolveMediaId(targetUrl, workingCookie) { newCookie ->
            if (newCookie.isNotBlank()) workingCookie = newCookie
        } ?: return IgActionResult.Unavailable("Publication Instagram introuvable")

        val likeUrl = "https://www.instagram.com/api/v1/web/likes/$mediaId/like/"
        val likeBody = FormBody.Builder().build()
        val likeOutcome = executeIgPostForm(
            url = likeUrl,
            cookieHeader = workingCookie,
            formBody = likeBody,
            referer = if (DomainWhitelist.isSiteUrl(targetUrl, com.example.domain.SiteTarget.INSTAGRAM)) {
                targetUrl
            } else {
                "https://www.instagram.com/"
            },
        )
        val finalCookie = likeOutcome.updatedCookie.ifBlank { workingCookie }
        checkIgErrorOutcome(likeOutcome)?.let { return it }

        val resObj = parseJsonObjectSafe(likeOutcome.body)
        val status = resObj?.optString("status", "")
        return if (status == "ok" || likeOutcome.isSuccess) {
            IgActionResult.Success(
                alreadyDone = false,
                detail = "J'aime envoyé (media $mediaId)",
                updatedIgCookie = finalCookie,
            )
        } else {
            val msg = extractJsonMessage(resObj)
            if (likeOutcome.statusCode == 400 && msg.lowercase().contains("sorry")) {
                IgActionResult.Unavailable("Publication supprimée ou inaccessible")
            } else {
                IgActionResult.Failed(msg.ifBlank { "Like refusé HTTP ${likeOutcome.statusCode}" })
            }
        }
    }

    private fun resolveMediaId(
        targetUrl: String,
        igCookieHeader: String,
        onCookieUpdated: (String) -> Unit,
    ): String? {
        val shortcode = extractShortcodeFromUrl(targetUrl)
        if (!shortcode.isNullOrBlank()) {
            shortcodeToMediaId(shortcode)?.let { return it }
        }
        val cleanUrl = targetUrl.trim()
        if (!DomainWhitelist.validateUrl(cleanUrl).isAllowed) return null
        val outcome = executeGet(
            url = cleanUrl,
            cookieHeader = igCookieHeader,
            accept = "text/html,application/xhtml+xml,*/*;q=0.8",
            referer = "https://www.instagram.com/",
            isXmlHttp = false,
        )
        onCookieUpdated(outcome.updatedCookie)
        if (!outcome.isSuccess) return null
        val body = outcome.body
        val metaMatch = Regex("""instagram://media\?id=(\d+)""").find(body)
            ?: Regex(""""media_id"\s*:\s*"(\d+)"""").find(body)
            ?: Regex(""""pk"\s*:\s*"?(\d{10,})"?""").find(body)
        return metaMatch?.groupValues?.getOrNull(1)
    }

    private fun checkIgErrorOutcome(outcome: HttpOutcome): IgActionResult? {
        if (outcome.sessionExpired) {
            return IgActionResult.SessionExpired(outcome.error ?: "Session Instagram expirée")
        }
        if (outcome.statusCode == 429) {
            return IgActionResult.ShieldTriggered(
                blockKind = "http_429",
                detail = "Instagram HTTP 429",
                retryAfterSeconds = outcome.retryAfterSeconds,
            )
        }
        val bodyLower = outcome.body.lowercase()
        val obj = parseJsonObjectSafe(outcome.body)
        val msg = obj?.optString("message", "")?.lowercase().orEmpty()
        val errType = obj?.optString("error_type", "")?.lowercase().orEmpty()
        val feedback = obj?.optBoolean("feedback_required", false) == true ||
            msg.contains("feedback_required") || bodyLower.contains("feedback_required")
        if (feedback) {
            return IgActionResult.ShieldTriggered("feedback_required", "Instagram feedback_required")
        }
        val checkpoint = bodyLower.contains("checkpoint_required") ||
            bodyLower.contains("challenge_required") ||
            msg.contains("checkpoint") ||
            msg.contains("challenge") ||
            outcome.finalUrl.lowercase().contains("/challenge/")
        if (checkpoint) {
            return IgActionResult.ShieldTriggered("checkpoint_required", "Instagram checkpoint/challenge")
        }
        if (msg == "login_required" || errType == "login_required" || outcome.statusCode == 401 || outcome.statusCode == 403) {
            return IgActionResult.SessionExpired("Session Instagram expirée ($msg)")
        }
        if (bodyLower.contains("spam") || msg.contains("try again later") || msg.contains("wait a few minutes")) {
            return IgActionResult.ShieldTriggered("feedback_required", "Instagram action temporairement limitée")
        }
        return null
    }

    private data class HttpOutcome(
        val statusCode: Int,
        val body: String,
        val finalUrl: String,
        val updatedCookie: String,
        val retryAfterSeconds: Int? = null,
        val sessionExpired: Boolean = false,
        val error: String? = null,
    ) {
        val isSuccess: Boolean get() = statusCode in 200..299
    }

    private fun executeGet(
        url: String,
        cookieHeader: String,
        accept: String,
        referer: String,
        isXmlHttp: Boolean,
    ): HttpOutcome {
        val validation = DomainWhitelist.validateUrl(url)
        if (!validation.isAllowed) {
            return HttpOutcome(0, "", url, cookieHeader, error = validation.reason)
        }
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Accept", accept)
            .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8")
            .header("Cookie", cookieHeader)
            .header("Referer", referer)
        if (isXmlHttp) {
            builder.header("X-Requested-With", "XMLHttpRequest")
        }
        return runCall(builder.build(), cookieHeader)
    }

    private fun executePostJson(
        url: String,
        cookieHeader: String,
        jsonBody: String,
        referer: String,
        origin: String,
    ): HttpOutcome {
        val validation = DomainWhitelist.validateUrl(url)
        if (!validation.isAllowed) {
            return HttpOutcome(0, "", url, cookieHeader, error = validation.reason)
        }
        val builder = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8")
            .header("Cookie", cookieHeader)
            .header("Origin", origin)
            .header("Referer", referer)
            .header("X-Requested-With", "XMLHttpRequest")
        extractCookieValue(cookieHeader, "XSRF-TOKEN")?.let { raw ->
            val decoded = try {
                URLDecoder.decode(raw, "UTF-8")
            } catch (_: Exception) {
                raw
            }
            builder.header("X-XSRF-TOKEN", decoded)
        }
        return runCall(builder.build(), cookieHeader)
    }

    private fun executeIgGet(
        url: String,
        cookieHeader: String,
        referer: String,
    ): HttpOutcome {
        val validation = DomainWhitelist.validateUrl(url)
        if (!validation.isAllowed) {
            return HttpOutcome(0, "", url, cookieHeader, error = validation.reason)
        }
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8")
            .header("Cookie", cookieHeader)
            .header("Referer", referer)
            .header("Origin", "https://www.instagram.com")
            .header("X-IG-App-ID", IG_APP_ID)
            .header("X-ASBD-ID", IG_ASBD_ID)
            .header("X-Requested-With", "XMLHttpRequest")
        extractCookieValue(cookieHeader, "csrftoken")?.let { csrf ->
            builder.header("X-CSRFToken", csrf)
        }
        return runCall(builder.build(), cookieHeader)
    }

    private fun executeIgPostForm(
        url: String,
        cookieHeader: String,
        formBody: FormBody,
        referer: String,
    ): HttpOutcome {
        val validation = DomainWhitelist.validateUrl(url)
        if (!validation.isAllowed) {
            return HttpOutcome(0, "", url, cookieHeader, error = validation.reason)
        }
        val builder = Request.Builder()
            .url(url)
            .post(formBody)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8")
            .header("Cookie", cookieHeader)
            .header("Referer", referer)
            .header("Origin", "https://www.instagram.com")
            .header("X-IG-App-ID", IG_APP_ID)
            .header("X-ASBD-ID", IG_ASBD_ID)
            .header("X-Requested-With", "XMLHttpRequest")
        extractCookieValue(cookieHeader, "csrftoken")?.let { csrf ->
            builder.header("X-CSRFToken", csrf)
        }
        return runCall(builder.build(), cookieHeader)
    }

    private fun runCall(request: Request, previousCookie: String): HttpOutcome {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                val body = response.body?.string().orEmpty()
                val setCookies = response.headers("Set-Cookie")
                val mergedCookie = mergeSetCookies(previousCookie, setCookies)
                val retryAfter = response.header("Retry-After")?.let {
                    PrSmartSessionTracker.parseRetryAfterSeconds(it, fallbackSeconds = 45)
                }
                val expired = response.code == 401 ||
                    (response.code == 403 && body.lowercase().let { it.contains("login") || it.contains("unauth") }) ||
                    DomainWhitelist.looksLikeLoginPath(finalUrl)
                HttpOutcome(
                    statusCode = response.code,
                    body = body,
                    finalUrl = finalUrl,
                    updatedCookie = mergedCookie,
                    retryAfterSeconds = retryAfter,
                    sessionExpired = expired,
                )
            }
        } catch (e: Exception) {
            HttpOutcome(
                statusCode = 0,
                body = "",
                finalUrl = request.url.toString(),
                updatedCookie = previousCookie,
                error = e.message ?: "Erreur réseau",
            )
        }
    }

    private fun parsePrPayload(
        jsonText: String,
        rawHtml: String?,
        updatedCookie: String,
    ): PrTasksFetchResult? {
        val obj = parseJsonObjectSafe(jsonText) ?: return null
        return parsePrJsonObject(obj, rawHtml, updatedCookie)
    }

    private fun parsePrJsonObject(
        root: JSONObject,
        rawHtml: String?,
        updatedCookie: String,
    ): PrTasksFetchResult {
        val rowsArray = findTaskRowsArray(root)
        val tasks = mutableListOf<PrTaskItem>()
        if (rowsArray != null) {
            for (i in 0 until rowsArray.length()) {
                val row = rowsArray.optJSONObject(i) ?: continue
                val id = row.optString("id", "").ifBlank {
                    row.optLong("id", 0L).takeIf { it > 0L }?.toString().orEmpty()
                }.trim()
                if (id.isEmpty()) continue
                val rawType = row.optString("type", "")
                    .ifBlank { row.optString("action", "") }
                    .ifBlank { row.optString("task_type", "") }
                val rawPlatform = row.optString("platform", "")
                    .ifBlank { row.optString("network", "") }
                    .ifBlank { row.optString("social", "") }
                    .lowercase()
                val targetUrl = row.optString("target", "")
                    .ifBlank { row.optString("url", "") }
                    .ifBlank { row.optString("link", "") }
                    .ifBlank { row.optString("target_url", "") }
                    .trim()
                val isIg = rawPlatform.contains("insta") ||
                    rawPlatform == "ig" ||
                    targetUrl.contains("instagram.com", ignoreCase = true) ||
                    (rawPlatform.isBlank() && targetUrl.isBlank())
                val kind = classifyTaskKind(rawType, targetUrl)
                val reward = row.optDouble("reward").takeIf { !it.isNaN() }
                val status = row.optString("status", "")
                tasks.add(
                    PrTaskItem(
                        id = id,
                        kind = kind,
                        platform = if (isIg) "instagram" else "other",
                        targetUrl = targetUrl,
                        reward = reward,
                        status = status,
                    )
                )
            }
        }

        val stats = extractStatsFromCab(root)
        val pauseInfo = detectPauseFromJsonOrHtml(root, rawHtml)
        return PrTasksFetchResult.Success(
            tasks = tasks,
            stats = stats,
            pauseHint = pauseInfo.first,
            pauseSeconds = pauseInfo.second,
            pausePlatform = pauseInfo.third,
            updatedPrCookie = updatedCookie,
        )
    }

    private fun detectPauseFromJsonOrHtml(
        root: JSONObject,
        rawHtml: String?,
    ): Triple<String?, Int?, String> {
        val hintText = buildString {
            root.optString("message", "").takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
            root.optString("notice", "").takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
            root.optString("pause_reason", "").takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
            root.optString("warning", "").takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
            if (!rawHtml.isNullOrBlank()) {
                val stripped = rawHtml
                    .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                val alertMatch = Regex(
                    """(?:limit|pause|cooldown|patientez|temporaire|wait|blocked|suspend)[^.]{0,140}""",
                    RegexOption.IGNORE_CASE,
                ).find(stripped)
                if (alertMatch != null) append(alertMatch.value)
            }
        }.trim()

        if (hintText.isBlank()) return Triple(null, null, "generic")

        val explicitSecs = root.optInt("wait_seconds", 0).takeIf { it > 0 }
            ?: root.optInt("pause_seconds", 0).takeIf { it > 0 }
            ?: parseTimerSecondsFromText(hintText)

        if (explicitSecs == null && !hintText.lowercase().let {
                it.contains("pause") || it.contains("limite") || it.contains("limit") || it.contains("cooldown")
            }
        ) {
            return Triple(null, null, "generic")
        }

        val platform = when {
            AutoTaskEngine.isPauseForOtherPlatform(hintText) -> "other"
            hintText.contains("instagram", ignoreCase = true) || hintText.contains("ig", ignoreCase = true) -> "instagram"
            else -> "generic"
        }
        return Triple(hintText.take(180), explicitSecs, platform)
    }

    companion object {
        private const val IG_APP_ID = "936619743392459"
        private const val IG_ASBD_ID = "129477"
        private const val IG_SHORTCODE_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun shortcodeToMediaId(shortcode: String): String? {
            val clean = shortcode.trim().substringBefore('?').substringBefore('/').trim()
            if (clean.isEmpty() || clean.length > 28) return null
            var id = BigInteger.ZERO
            val base = BigInteger.valueOf(64L)
            for (ch in clean) {
                val idx = IG_SHORTCODE_ALPHABET.indexOf(ch)
                if (idx < 0) return null
                id = id.multiply(base).add(BigInteger.valueOf(idx.toLong()))
            }
            return id.toString()
        }

        fun extractShortcodeFromUrl(rawUrl: String): String? {
            val match = Regex("""instagram\.com/(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
                .find(rawUrl.trim())
            return match?.groupValues?.getOrNull(1)
        }

        fun extractUsernameFromUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() || AutoTaskEngine.isBlockedTargetInstagramUrl(trimmed)) return null
            val withoutProto = trimmed.replace(Regex("""^https?://(?:www\.|m\.)?instagram\.com""", RegexOption.IGNORE_CASE), "")
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
            if (withoutProto.isEmpty()) return null
            val segs = withoutProto.split('/').filter { it.isNotBlank() }
            if (segs.isEmpty()) return null
            val candidate = if (segs[0] == "_u" && segs.size > 1) segs[1] else segs[0]
            if (candidate.lowercase() in setOf("p", "reel", "reels", "tv", "stories", "explore", "accounts", "direct")) {
                return null
            }
            val clean = candidate.removePrefix("@").trim()
            return clean.takeIf { it.matches(Regex("""^[A-Za-z0-9._]{1,35}$""")) }
        }

        fun classifyTaskKind(rawType: String?, targetUrl: String?): String {
            val t = rawType?.trim()?.lowercase().orEmpty()
            val u = targetUrl?.trim()?.lowercase().orEmpty()
            return when {
                t.contains("like") || t.contains("aim") || t.contains("coeur") ||
                    u.contains("/p/") || u.contains("/reel/") || u.contains("/reels/") || u.contains("/tv/") -> "like"
                t.contains("follow") || t.contains("sub") || t.contains("abon") ||
                    !extractUsernameFromUrl(u).isNullOrBlank() -> "follow"
                else -> "other"
            }
        }

        fun extractCabDataJson(html: String): JSONObject? {
            if (html.isBlank()) return null
            val match = Regex("""<script[^>]*id=["']cab-data["'][^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
                .find(html) ?: return null
            val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (raw.isEmpty()) return null
            return parseJsonObjectSafe(raw)
        }

        fun extractStatsFromCab(root: JSONObject): PrStatsSnapshot {
            val userObj = root.optJSONObject("user")
            val summaryObj = root.optJSONObject("summary")
                ?: root.optJSONObject("stats")
                ?: root.optJSONObject("counts")
                ?: root.optJSONObject("counters")

            fun pickDouble(vararg pairs: Pair<JSONObject?, String>): Double? {
                for ((obj, key) in pairs) {
                    if (obj != null && obj.has(key) && !obj.isNull(key)) {
                        val v = obj.optDouble(key)
                        if (!v.isNaN()) return v
                    }
                }
                return null
            }

            fun pickInt(vararg pairs: Pair<JSONObject?, String>): Int? {
                for ((obj, key) in pairs) {
                    if (obj != null && obj.has(key) && !obj.isNull(key)) {
                        return obj.optInt(key)
                    }
                }
                return null
            }

            val balance = pickDouble(
                root to "balance",
                userObj to "balance",
                summaryObj to "balance",
            )
            val paidTotal = pickDouble(
                root to "paid_total",
                userObj to "paid_total",
                summaryObj to "paid_total",
                summaryObj to "earned",
            )
            val todayGain = pickDouble(
                root to "today_gain",
                summaryObj to "today_gain",
                summaryObj to "gain",
            )
            val todayCount = pickInt(
                root to "today_count",
                summaryObj to "today_count",
                summaryObj to "today",
            )
            val verifying = pickInt(
                summaryObj to "pending_review",
                summaryObj to "verifying",
                summaryObj to "pending",
            )
            val validated = pickInt(
                summaryObj to "approved",
                summaryObj to "paid",
                summaryObj to "validated",
                summaryObj to "completed",
            )
            val rejected = pickInt(
                summaryObj to "rejected",
                summaryObj to "declined",
            )
            val inProgress = pickInt(
                summaryObj to "in_progress",
                summaryObj to "active",
            )

            return PrStatsSnapshot(
                balance = balance,
                inProgress = inProgress,
                verifying = verifying,
                rejected = rejected,
                validated = validated,
                todayGain = todayGain,
                todayCount = todayCount,
                paidTotal = paidTotal,
            )
        }

        fun mergeSetCookies(existingHeader: String, setCookieHeaders: List<String>): String {
            if (setCookieHeaders.isEmpty()) return existingHeader
            val map = parseCookieMap(existingHeader)
            var changed = false
            for (header in setCookieHeaders) {
                val firstSeg = header.substringBefore(';').trim()
                val eq = firstSeg.indexOf('=')
                if (eq <= 0) continue
                val name = firstSeg.substring(0, eq).trim()
                val value = firstSeg.substring(eq + 1).trim()
                if (name.isEmpty()) continue
                if (value.equals("deleted", ignoreCase = true) || value == "\"\"" || value.isEmpty()) {
                    if (map.remove(name) != null) changed = true
                } else if (map[name] != value) {
                    map[name] = value
                    changed = true
                }
            }
            if (!changed) return existingHeader
            return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }

        fun parseCookieMap(cookieHeader: String): LinkedHashMap<String, String> {
            val map = LinkedHashMap<String, String>()
            for (seg in cookieHeader.split(';')) {
                val eq = seg.indexOf('=')
                if (eq <= 0) continue
                val key = seg.substring(0, eq).trim()
                val valStr = seg.substring(eq + 1).trim()
                if (key.isNotEmpty() && valStr.isNotEmpty()) {
                    map[key] = valStr
                }
            }
            return map
        }

        fun extractCookieValue(cookieHeader: String, targetName: String): String? {
            return parseCookieMap(cookieHeader).entries
                .firstOrNull { it.key.equals(targetName, ignoreCase = true) }
                ?.value
        }

        private fun parseJsonObjectSafe(raw: String?): JSONObject? {
            if (raw.isNullOrBlank()) return null
            return try {
                val v = JSONTokener(raw.trim()).nextValue()
                v as? JSONObject
            } catch (_: Exception) {
                null
            }
        }

        private fun findTaskRowsArray(root: JSONObject): JSONArray? {
            root.optJSONArray("tasks")?.let { return it }
            root.optJSONArray("rows")?.let { return it }
            root.optJSONArray("items")?.let { return it }
            root.optJSONObject("page")?.optJSONObject("list")?.optJSONArray("rows")?.let { return it }
            root.optJSONObject("list")?.optJSONArray("rows")?.let { return it }
            root.optJSONObject("data")?.let { data ->
                data.optJSONArray("tasks")?.let { return it }
                data.optJSONArray("rows")?.let { return it }
                data.optJSONObject("list")?.optJSONArray("rows")?.let { return it }
            }
            return null
        }

        private fun extractUrlFromJson(obj: JSONObject?): String? {
            if (obj == null) return null
            val keys = listOf("target_url", "target", "url", "link")
            for (k in keys) {
                val v = obj.optString(k, "").trim()
                if (v.startsWith("https://")) return v
            }
            obj.optJSONObject("task")?.let { task ->
                for (k in keys) {
                    val v = task.optString(k, "").trim()
                    if (v.startsWith("https://")) return v
                }
            }
            return null
        }

        private fun extractJsonMessage(obj: JSONObject?): String {
            if (obj == null) return ""
            for (k in listOf("message", "error", "detail", "reason", "status_text")) {
                val v = obj.optString(k, "").trim()
                if (v.isNotBlank() && v != "ok") return v
            }
            return ""
        }

        private fun parseTimerSecondsFromText(text: String): Int? {
            val mmSs = Regex("""(\d{1,3}):(\d{2})""").find(text)
            if (mmSs != null) {
                val m = mmSs.groupValues[1].toIntOrNull() ?: 0
                val s = mmSs.groupValues[2].toIntOrNull() ?: 0
                return (m * 60 + s).coerceAtLeast(10)
            }
            val minMatch = Regex("""(\d{1,3})\s*(?:min|minutes?|m)\b""", RegexOption.IGNORE_CASE).find(text)
            if (minMatch != null) {
                val m = minMatch.groupValues[1].toIntOrNull() ?: return null
                return (m * 60).coerceAtLeast(30)
            }
            val secMatch = Regex("""(\d{1,4})\s*(?:sec|secondes?|seconds?|s)\b""", RegexOption.IGNORE_CASE).find(text)
            if (secMatch != null) {
                return secMatch.groupValues[1].toIntOrNull()?.coerceAtLeast(5)
            }
            return null
        }

        private fun looksLikePrLoginHtml(body: String, finalUrl: String): Boolean {
            if (DomainWhitelist.looksLikeLoginPath(finalUrl)) return true
            val lower = body.lowercase()
            return lower.contains("action=\"/login\"") ||
                lower.contains("name=\"password\"") && lower.contains("pr.social")
        }
    }
}
