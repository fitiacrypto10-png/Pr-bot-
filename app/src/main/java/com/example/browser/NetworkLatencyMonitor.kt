package com.example.browser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class VerifySpeedMode(
    val id: String,
    val label: String,
    val shortLabel: String,
) {
    SAFE("safe", "Prudente", "Prudente"),
    AUTO("auto", "Auto (ms)", "Auto"),
    HIGH("high", "Haute vitesse", "Haute"),
    ;

    companion object {
        fun fromId(raw: String?): VerifySpeedMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
    }
}

enum class NetworkQuality(val label: String) {
    EXCELLENT("Très rapide"),
    GOOD("Rapide"),
    MODERATE("Moyenne"),
    SLOW("Lente"),
    VERY_SLOW("Très lente"),
    UNKNOWN("Auto"),
    ;

    companion object {
        fun fromLatencyMs(latencyMs: Int?): NetworkQuality = when {
            latencyMs == null || latencyMs <= 0 -> UNKNOWN
            latencyMs < 150 -> EXCELLENT
            latencyMs < 320 -> GOOD
            latencyMs < 600 -> MODERATE
            latencyMs < 1_000 -> SLOW
            else -> VERY_SLOW
        }
    }
}

data class AdaptiveFollowTimings(
    val effectiveLatencyMs: Int,
    val speedMode: VerifySpeedMode,
    val initialConfirmDelayMs: Long,
    val pollIntervalMs: Long,
    val stabilityCheckDelayMs: Long,
    val retryCooldownMs: Long,
    val prVerifyWaitMs: Long,
    val maxFollowAttempts: Int,
    val maxConfirmPolls: Int,
    val igPageLoadTimeoutMs: Long = 24_000L,
    val igRenderWaitTimeoutMs: Long = 12_000L,
    val igRenderPollIntervalMs: Long = 550L,
) {
    val estimatedConfirmTotalMs: Long
        get() = initialConfirmDelayMs + stabilityCheckDelayMs

    val displayConfirmSeconds: String
        get() = String.format(Locale.US, "%.1fs", estimatedConfirmTotalMs / 1000.0)

    val displayPrWaitSeconds: String
        get() = String.format(Locale.US, "%.1fs", prVerifyWaitMs / 1000.0)
}

data class NetworkLatencySnapshot(
    val latencyMs: Int? = null,
    val quality: NetworkQuality = NetworkQuality.UNKNOWN,
    val measuredAtMs: Long = 0L,
    val probeTarget: String = "",
    val error: String? = null,
) {
    val isValid: Boolean
        get() = latencyMs != null && latencyMs > 0
}

/**
 * Measures real HTTPS network latency (RTT in milliseconds) and computes adaptive
 * Instagram follow-confirmation + PR.SOCIAL verification timings for every mobile operator.
 */
object NetworkLatencyMonitor {

    const val DEFAULT_FALLBACK_LATENCY_MS = 320
    const val AUTO_REMEASURE_INTERVAL_MS = 5 * 60_000L

    private val probeUrls = listOf(
        "Instagram" to "https://www.instagram.com/robots.txt",
        "PR.SOCIAL" to "https://pr.social/favicon.ico",
        "Réseau" to "https://clients3.google.com/generate_204",
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Pure deterministic calculation so every network latency (ms) and speed preset
     * produces predictable, safe confirmation delays (and is easy to unit-test).
     */
    fun computeTimings(
        latencyMs: Int?,
        speedMode: VerifySpeedMode = VerifySpeedMode.AUTO,
    ): AdaptiveFollowTimings {
        val rtt = (latencyMs?.takeIf { it > 0 } ?: DEFAULT_FALLBACK_LATENCY_MS).coerceIn(30, 3_000)
        val multiplier = when (speedMode) {
            VerifySpeedMode.HIGH -> 0.65
            VerifySpeedMode.AUTO -> 1.0
            VerifySpeedMode.SAFE -> 1.35
        }

        val initialConfirmDelayMs = ((rtt * 2.2 + 500.0) * multiplier)
            .roundToInt()
            .toLong()
            .coerceIn(450L, 4_500L)

        val pollIntervalMs = ((rtt * 1.1 + 250.0) * multiplier)
            .roundToInt()
            .toLong()
            .coerceIn(250L, 1_500L)

        val stabilityCheckDelayMs = ((rtt * 2.5 + 800.0) * multiplier)
            .roundToInt()
            .toLong()
            .coerceIn(750L, 4_200L)

        val retryCooldownMs = ((rtt * 1.4 + 400.0) * multiplier)
            .roundToInt()
            .toLong()
            .coerceIn(300L, 2_000L)

        val prVerifyWaitMs = when (speedMode) {
            VerifySpeedMode.HIGH -> (2_600.0 + rtt * 1.5).roundToInt().toLong().coerceIn(2_600L, 6_000L)
            VerifySpeedMode.AUTO -> (3_600.0 + rtt * 1.8).roundToInt().toLong().coerceIn(3_600L, 7_500L)
            VerifySpeedMode.SAFE -> (4_500.0 + rtt * 2.2).roundToInt().toLong().coerceIn(4_500L, 9_000L)
        }

        val maxConfirmPolls = when (speedMode) {
            VerifySpeedMode.HIGH -> if (rtt >= 600) 6 else 5
            VerifySpeedMode.AUTO -> if (rtt >= 600) 8 else 6
            VerifySpeedMode.SAFE -> if (rtt >= 600) 10 else 7
        }

        val igPageLoadTimeoutMs = when (speedMode) {
            VerifySpeedMode.HIGH -> (14_000.0 + rtt * 10.0).roundToInt().toLong().coerceIn(16_000L, 28_000L)
            VerifySpeedMode.AUTO -> (18_000.0 + rtt * 12.0).roundToInt().toLong().coerceIn(20_000L, 35_000L)
            VerifySpeedMode.SAFE -> (22_000.0 + rtt * 14.0).roundToInt().toLong().coerceIn(25_000L, 42_000L)
        }

        val igRenderWaitTimeoutMs = when (speedMode) {
            VerifySpeedMode.HIGH -> (7_000.0 + rtt * 6.0).roundToInt().toLong().coerceIn(8_000L, 16_000L)
            VerifySpeedMode.AUTO -> (10_000.0 + rtt * 8.0).roundToInt().toLong().coerceIn(12_000L, 22_000L)
            VerifySpeedMode.SAFE -> (13_000.0 + rtt * 10.0).roundToInt().toLong().coerceIn(15_000L, 28_000L)
        }

        val igRenderPollIntervalMs = ((rtt * 0.6 + 420.0) * multiplier)
            .roundToInt()
            .toLong()
            .coerceIn(450L, 1_000L)

        return AdaptiveFollowTimings(
            effectiveLatencyMs = rtt,
            speedMode = speedMode,
            initialConfirmDelayMs = initialConfirmDelayMs,
            pollIntervalMs = pollIntervalMs,
            stabilityCheckDelayMs = stabilityCheckDelayMs,
            retryCooldownMs = retryCooldownMs,
            prVerifyWaitMs = prVerifyWaitMs,
            maxFollowAttempts = 3,
            maxConfirmPolls = maxConfirmPolls,
            igPageLoadTimeoutMs = igPageLoadTimeoutMs,
            igRenderWaitTimeoutMs = igRenderWaitTimeoutMs,
            igRenderPollIntervalMs = igRenderPollIntervalMs,
        )
    }

    /**
     * Measures real network round-trip latency against Instagram (with PR.SOCIAL and
     * connectivity fallback). Performs a quick warmup + timed HEAD request on the same
     * host when possible so TLS setup doesn't inflate the displayed operator ping.
     */
    suspend fun measureLatency(): NetworkLatencySnapshot = withContext(Dispatchers.IO) {
        var lastError: String? = null
        for ((label, url) in probeUrls) {
            val firstMs = singleHeadPingMs(url)
            if (firstMs != null) {
                // Second request reuses the warm HTTP/TLS socket -> true operator RTT in ms
                val secondMs = singleHeadPingMs(url)
                val finalMs = (secondMs ?: firstMs).coerceIn(15, 9_999)
                return@withContext NetworkLatencySnapshot(
                    latencyMs = finalMs,
                    quality = NetworkQuality.fromLatencyMs(finalMs),
                    measuredAtMs = System.currentTimeMillis(),
                    probeTarget = label,
                    error = null,
                )
            } else {
                lastError = "Timeout ($label)"
            }
        }
        NetworkLatencySnapshot(
            latencyMs = null,
            quality = NetworkQuality.UNKNOWN,
            measuredAtMs = System.currentTimeMillis(),
            probeTarget = "",
            error = lastError ?: "Réseau inaccessible",
        )
    }

    private fun singleHeadPingMs(url: String): Int? {
        return try {
            val request = Request.Builder()
                .url(url)
                .head()
                .header("Cache-Control", "no-cache")
                .build()
            val startNs = System.nanoTime()
            httpClient.newCall(request).execute().use { response ->
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt()
                // Any HTTP response (even 403/404/204/302) proves real server round-trip completed
                if (response.code in 100..599 && elapsedMs > 0) elapsedMs else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
