package com.example.browser

import kotlin.math.ceil

enum class CabTaskStatus {
    VERIFYING,
    APPROVED,
    REJECTED,
    IN_PROGRESS,
    OTHER,
}

/**
 * Tracks anti-ban shield cooldowns (Instagram feedback/checkpoint/429),
 * PR.SOCIAL "follows are being checked" bypass locks, and task-ID deduplication
 * with TTL so AutoTaskEngine stays modular and never freezes overnight.
 */
class PrSmartSessionTracker {
    private val skippedTaskKeys = mutableMapOf<String, Long>()
    private val pendingIgAlerts = java.util.concurrent.atomic.AtomicReference<Pair<Int, Int>?>(null)

    @Volatile
    private var igShieldUntilMs: Long = 0L

    @Volatile
    var igShieldReason: String = ""
        private set

    @Volatile
    private var followPausedUntilMs: Long = 0L

    @Volatile
    private var prRateLimitedUntilMs: Long = 0L

    fun recordIgHttpAlert(statusCode: Int, retryAfterHeader: String?) {
        if (statusCode == 429) {
            val retrySecs = parseRetryAfterSeconds(retryAfterHeader, fallbackSeconds = IG_SHIELD_SOFT_SECONDS)
            pendingIgAlerts.set(statusCode to retrySecs)
        }
    }

    fun consumePendingIgHttpAlert(): Pair<Int, Int>? = pendingIgAlerts.getAndSet(null)

    fun engageIgShield(
        kind: String,
        nowMs: Long = System.currentTimeMillis(),
        explicitSeconds: Int? = null,
    ): Int {
        val normalized = kind.trim().lowercase()
        val durationSeconds = explicitSeconds?.coerceIn(15 * 60, 60 * 60) ?: when {
            normalized.contains("checkpoint") || normalized.contains("challenge") -> IG_SHIELD_HARD_SECONDS
            normalized.contains("feedback") || normalized.contains("429") -> IG_SHIELD_SOFT_SECONDS
            else -> IG_SHIELD_SOFT_SECONDS
        }
        val until = nowMs + durationSeconds * 1000L
        if (until > igShieldUntilMs) {
            igShieldUntilMs = until
            igShieldReason = when {
                normalized.contains("checkpoint") -> "Checkpoint IG"
                normalized.contains("challenge") -> "Vérification IG"
                normalized.contains("feedback") -> "Feedback IG"
                normalized.contains("429") -> "HTTP 429 IG"
                else -> "Protection IG"
            }
        }
        return remainingSeconds(igShieldUntilMs, nowMs)
    }

    fun igShieldRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int =
        remainingSeconds(igShieldUntilMs, nowMs)

    fun isIgShieldActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        igShieldRemainingSeconds(nowMs) > 0

    fun clearIgShield() {
        igShieldUntilMs = 0L
        igShieldReason = ""
        pendingIgAlerts.set(null)
    }

    fun pauseFollowsForReview(
        nowMs: Long = System.currentTimeMillis(),
        durationSeconds: Int = FOLLOW_REVIEW_PAUSE_SECONDS,
    ): Int {
        val safeSecs = durationSeconds.coerceIn(60, 15 * 60)
        val until = nowMs + safeSecs * 1000L
        if (until > followPausedUntilMs) {
            followPausedUntilMs = until
        }
        return remainingSeconds(followPausedUntilMs, nowMs)
    }

    fun followReviewRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int =
        remainingSeconds(followPausedUntilMs, nowMs)

    fun isFollowReviewPaused(nowMs: Long = System.currentTimeMillis()): Boolean =
        followReviewRemainingSeconds(nowMs) > 0

    fun engagePrRateLimit(
        retryAfterSeconds: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val clamped = retryAfterSeconds.coerceIn(15, 300)
        val until = nowMs + clamped * 1000L
        if (until > prRateLimitedUntilMs) {
            prRateLimitedUntilMs = until
        }
        return remainingSeconds(prRateLimitedUntilMs, nowMs)
    }

    fun prRateLimitRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int =
        remainingSeconds(prRateLimitedUntilMs, nowMs)

    fun rememberTaskKey(
        key: String,
        ttlMs: Long = DEFAULT_TASK_KEY_TTL_MS,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (key.isBlank()) return
        pruneExpiredKeys(nowMs)
        skippedTaskKeys[key] = nowMs + ttlMs
        while (skippedTaskKeys.size > MAX_CACHED_KEYS) {
            val oldest = skippedTaskKeys.entries.minByOrNull { it.value }?.key ?: break
            skippedTaskKeys.remove(oldest)
        }
    }

    fun removeTaskKey(key: String) {
        skippedTaskKeys.remove(key)
    }

    fun activeTaskKeys(nowMs: Long = System.currentTimeMillis()): Set<String> {
        pruneExpiredKeys(nowMs)
        return skippedTaskKeys.keys.toSet()
    }

    fun clearAll() {
        skippedTaskKeys.clear()
        pendingIgAlerts.set(null)
        igShieldUntilMs = 0L
        igShieldReason = ""
        followPausedUntilMs = 0L
        prRateLimitedUntilMs = 0L
    }

    private fun pruneExpiredKeys(nowMs: Long) {
        val it = skippedTaskKeys.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value <= nowMs) {
                it.remove()
            }
        }
    }

    private fun remainingSeconds(untilMs: Long, nowMs: Long): Int {
        val diff = untilMs - nowMs
        if (diff <= 0L) return 0
        return ceil(diff / 1000.0).toInt().coerceAtLeast(1)
    }

    companion object {
        const val IG_SHIELD_SOFT_SECONDS = 35 * 60
        const val IG_SHIELD_HARD_SECONDS = 50 * 60
        const val FOLLOW_REVIEW_PAUSE_SECONDS = 4 * 60
        const val DEFAULT_TASK_KEY_TTL_MS = 25 * 60 * 1000L
        const val MAX_CACHED_KEYS = 250

        fun parseRetryAfterSeconds(raw: String?, fallbackSeconds: Int = 30): Int {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return fallbackSeconds
            cleaned.toIntOrNull()?.let { return it.coerceIn(10, 3600) }
            val m = Regex("""(\d{1,4})\s*(?:s|sec|secondes?|seconds?)?""", RegexOption.IGNORE_CASE).find(cleaned)
            val parsed = m?.groupValues?.getOrNull(1)?.toIntOrNull()
            return (parsed ?: fallbackSeconds).coerceIn(10, 3600)
        }

        fun classifyCabRowStatus(rawStatus: String?): CabTaskStatus {
            val s = rawStatus?.trim()?.lowercase().orEmpty()
            return when {
                s in setOf("pending_review", "pending", "checking", "in_review", "review", "on_review", "verifying") ->
                    CabTaskStatus.VERIFYING
                s in setOf("approved", "paid", "completed", "done", "validated") ->
                    CabTaskStatus.APPROVED
                s in setOf("rejected", "declined", "failed", "canceled", "cancelled", "expired") ->
                    CabTaskStatus.REJECTED
                s in setOf("in_progress", "active", "started") ->
                    CabTaskStatus.IN_PROGRESS
                else -> CabTaskStatus.OTHER
            }
        }
    }
}

/**
 * Lightweight, zero-overhead fetch/XHR observers injected inside Instagram & PR.SOCIAL WebViews
 * to detect JSON block codes (feedback_required / checkpoint_required / 429) and PR API states
 * ("follows are being checked", Retry-After 429, 409, /api-check eligible) instantaneously.
 */
object WebViewApiHooks {
    const val IG_SHIELD_HOOK_JS: String = """
(function(){
  if (window.__pbIgHookInstalled) return;
  window.__pbIgHookInstalled = 1;
  var sigRe = /(feedback_required|checkpoint_required|challenge_required|sentry_block_restriction|action_blocked)/i;
  var manualReviewRe = /(examiner manuellement|manuellement (?:leurs|ses) abonn[ée]s|doit (?:valider|approuver|examiner|accepter)|doivent (?:valider|approuver|examiner|accepter)|valider votre demande|approuver votre demande|accepter votre demande|demande (?:d['’]abonnement|de suivi) (?:envoy[ée]e|en attente)|en attente d['’](?:approbation|validation)|certains comptes pr[ée]f[èe]rent|ce compte pr[ée]f[èe]re|dites-nous si vous pensez|dites-le-nous|manually review followers|some accounts prefer to|certain accounts prefer to|follow request sent|request to follow|pending approval|must approve your|needs to approve your|review this account before following|examiner ce compte avant de vous abonner|flag(?:ged)? for review|marqu[ée] pour examen)/i;
  var hardBlockRe = /(checkpoint_required|challenge_required|sentry_block_restriction)/i;
  var actionUrlRe = /\/(?:friendships|likes|web\/friendships|web\/likes|challenge|checkpoint)(?:\/|$)/i;
  var noiseUrlRe = /(?:logging|\/ajax\/bz|falco|metrics|rsrc\.php|cdninstagram|fbcdn)/i;
  function flagBlock(kind, status){
    window.__pbIgBlockFlag = { kind: String(kind || 'rate'), status: Number(status || 0), ts: Date.now() };
  }
  function isRealBlockPayload(txt, status){
    if (!txt || typeof txt !== 'string') return '';
    // Instagram's per-profile manual follower review popup sometimes rides inside a feedback_required JSON wrapper
    if (manualReviewRe.test(txt) && !hardBlockRe.test(txt)) return '';
    var m = txt.match(sigRe);
    if (!m || !m[1]) return '';
    // HTTP 4xx/5xx with explicit block signature is always real
    if (Number(status) >= 400) return m[1].toLowerCase();
    // On HTTP 200 OK, ignore schema/enum/config payloads — require explicit Instagram failure fields!
    var trimmed = txt.trim();
    if (trimmed.charAt(0) === '{') {
      try {
        var obj = JSON.parse(trimmed);
        var failed = obj && (obj.status === 'fail' || obj.spam === true || !!obj.checkpoint_url || !!obj.feedback_title);
        if (failed) return m[1].toLowerCase();
        var errField = obj && (obj.error_type || obj.message || obj.feedback_message || '');
        if (typeof errField === 'string' && sigRe.test(errField)) return errField.match(sigRe)[1].toLowerCase();
        return '';
      } catch(e) {}
    }
    if (/"status"\s*:\s*"fail"|"feedback_title"\s*:|"checkpoint_url"\s*:|"error_type"\s*:\s*"(?:feedback_required|checkpoint_required|challenge_required|sentry_block_restriction|action_blocked)"/i.test(txt)) {
      return m[1].toLowerCase();
    }
    return '';
  }
  function inspectText(txt, status, url){
    if (noiseUrlRe.test(String(url || ''))) return;
    if (Number(status) === 429) {
      if (actionUrlRe.test(String(url || ''))) flagBlock('http_429', 429);
      return;
    }
    var realKind = isRealBlockPayload(txt, status);
    if (realKind) flagBlock(realKind, status);
  }
  if (typeof window.fetch === 'function') {
    var origFetch = window.fetch;
    window.fetch = function(){
      return origFetch.apply(this, arguments).then(function(res){
        try {
          var url = (res && res.url) ? String(res.url) : '';
          if (res && !noiseUrlRe.test(url) && (res.status === 429 || /\/api\/|\/graphql|accounts\//i.test(url))) {
            if (res.status === 429) {
              if (actionUrlRe.test(url)) flagBlock('http_429', 429);
            } else if (res.clone) {
              res.clone().text().then(function(t){ inspectText(t, res.status, url); }).catch(function(){});
            }
          }
        } catch(e){}
        return res;
      });
    };
  }
  if (typeof XMLHttpRequest === 'function') {
    var origOpen = XMLHttpRequest.prototype.open;
    var origSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function(m, u){
      this.__pbUrl = String(u || '');
      return origOpen.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function(){
      this.addEventListener('load', function(){
        try {
          var u = this.__pbUrl || '';
          if (!noiseUrlRe.test(u) && (this.status === 429 || /\/api\/|\/graphql|accounts\//i.test(u))) {
            if (this.status === 429) {
              if (actionUrlRe.test(u)) flagBlock('http_429', 429);
            } else {
              inspectText(typeof this.responseText === 'string' ? this.responseText.slice(0, 2000) : '', this.status, u);
            }
          }
        } catch(e){}
      });
      return origSend.apply(this, arguments);
    };
  }
})();
"""

    const val PR_API_HOOK_JS: String = """
(function(){
  if (window.__pbPrHookInstalled) return;
  window.__pbPrHookInstalled = 1;
  window.__pbPrTaskCache = window.__pbPrTaskCache || {};
  function recordApi(url, status, retryAfter, bodyText){
    try {
      var data = null;
      if (bodyText && bodyText.trim().charAt(0) === '{') {
        try { data = JSON.parse(bodyText); } catch(e) {}
      }
      var msg = (data && (data.error || data.message || data.detail)) ? String(data.error || data.message || data.detail) : String(bodyText || '').slice(0, 300);
      var followLock = /follows?\s+(?:are|currently)\s+(?:being\s+)?checked|abonnements?\s+(?:sont\s+)?en\s+cours\s+de\s+v[ée]rification/i.test(msg);
      if (data && data.list && Array.isArray(data.list.rows)) {
        for (var i = 0; i < data.list.rows.length; i++) {
          var row = data.list.rows[i];
          if (row && row.id) window.__pbPrTaskCache[String(row.id)] = { id: row.id, reward: Number(row.reward || 0), type: row.type || row.action || '', target: row.target || '' };
        }
      }
      window.__pbLastPrApi = {
        ts: Date.now(),
        url: String(url || ''),
        status: Number(status || 0),
        retryAfter: retryAfter ? parseInt(retryAfter, 10) || 0 : 0,
        followLock: !!followLock,
        eligible: data && typeof data.eligible === 'boolean' ? data.eligible : null,
        code: data && data.code ? String(data.code) : '',
        ok: data && typeof data.ok === 'boolean' ? data.ok : null,
        msg: msg.slice(0, 220)
      };
    } catch(e){}
  }
  if (typeof window.fetch === 'function') {
    var origFetch = window.fetch;
    window.fetch = function(){
      return origFetch.apply(this, arguments).then(function(res){
        try {
          var url = (res && res.url) ? String(res.url) : '';
          if (/\/api\/(?:tasks|cabinet\/tasks)/i.test(url)) {
            var ra = res.headers && res.headers.get ? res.headers.get('Retry-After') : '';
            if (res.clone) {
              res.clone().text().then(function(t){ recordApi(url, res.status, ra, t); }).catch(function(){});
            }
          }
        } catch(e){}
        return res;
      });
    };
  }
  if (typeof XMLHttpRequest === 'function') {
    var origOpen = XMLHttpRequest.prototype.open;
    var origSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function(m, u){
      this.__pbPrUrl = String(u || '');
      return origOpen.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function(){
      this.addEventListener('load', function(){
        try {
          var u = this.__pbPrUrl || '';
          if (/\/api\/(?:tasks|cabinet\/tasks)/i.test(u)) {
            var ra = this.getResponseHeader ? this.getResponseHeader('Retry-After') : '';
            recordApi(u, this.status, ra, typeof this.responseText === 'string' ? this.responseText.slice(0, 6000) : '');
          }
        } catch(e){}
      });
      return origSend.apply(this, arguments);
    };
  }
})();
"""
}
