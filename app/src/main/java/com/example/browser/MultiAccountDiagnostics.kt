package com.example.browser

import android.app.ActivityManager
import android.content.Context
import java.util.Locale

enum class MultiCapacityLevel(val badgeLabel: String) {
    OPTIMAL("Capacité élevée"),
    MODERATE("Capacité moyenne"),
    LIMITED("Mémoire limitée"),
    ISOLATION_UNAVAILABLE("Non isolable"),
}

data class MultiAccountDiagnosticReport(
    val totalRamMb: Int,
    val availableRamMb: Int,
    val cpuCores: Int,
    val isLowRamDevice: Boolean,
    val isLowMemoryNow: Boolean,
    val multiProfileSupported: Boolean,
    val activeIsolatedWebViews: Int,
    val recommendedMaxParallel: Int,
    val capacityLevel: MultiCapacityLevel,
    val isolationLabel: String,
    val adviceMessage: String,
) {
    val totalRamGbLabel: String
        get() = formatGb(totalRamMb)

    val availableRamGbLabel: String
        get() = formatGb(availableRamMb)

    fun warningForCount(requestedCount: Int): String? {
        if (!multiProfileSupported && requestedCount > 1) {
            return "Isolation multi-profils non disponible sur ce WebView : seul 1 compte est sûr."
        }
        if (requestedCount > recommendedMaxParallel) {
            return "Votre téléphone conseille max $recommendedMaxParallel navigateur(s) en parallèle (risque de ralentissement à $requestedCount)."
        }
        return null
    }

    private fun formatGb(mb: Int): String {
        val gb = (mb / 1024.0).coerceAtLeast(0.0)
        return String.format(Locale.US, "%.1f Go", gb)
    }
}

/**
 * Inspects real Android device memory, CPU cores, and Chromium MULTI_PROFILE support
 * to advise a safe maximum number of parallel isolated browser accounts.
 */
object MultiAccountDiagnostics {

    fun inspect(
        context: Context,
        multiProfileSupported: Boolean,
        activeIsolatedWebViews: Int = 0,
    ): MultiAccountDiagnosticReport {
        val memInfo = ActivityManager.MemoryInfo()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        var isLowRam = false
        if (am != null) {
            try {
                am.getMemoryInfo(memInfo)
                isLowRam = am.isLowRamDevice
            } catch (_: Throwable) {
                // Keep safe fallback defaults
            }
        }
        val totalRamMb = if (memInfo.totalMem > 0L) (memInfo.totalMem / (1024L * 1024L)).toInt() else 3_072
        val availableRamMb = if (memInfo.availMem > 0L) (memInfo.availMem / (1024L * 1024L)).toInt() else 1_024
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        return evaluate(
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            cpuCores = cpuCores,
            isLowRamDevice = isLowRam,
            isLowMemoryNow = memInfo.lowMemory,
            multiProfileSupported = multiProfileSupported,
            activeIsolatedWebViews = activeIsolatedWebViews.coerceAtLeast(0),
        )
    }

    /**
     * Pure deterministic capacity advisor (safe to unit-test across phone tiers).
     */
    fun evaluate(
        totalRamMb: Int,
        availableRamMb: Int,
        cpuCores: Int,
        isLowRamDevice: Boolean,
        isLowMemoryNow: Boolean,
        multiProfileSupported: Boolean,
        activeIsolatedWebViews: Int = 0,
    ): MultiAccountDiagnosticReport {
        val safeTotal = totalRamMb.coerceAtLeast(512)
        val safeAvail = availableRamMb.coerceAtLeast(0)
        val safeCores = cpuCores.coerceAtLeast(1)

        if (!multiProfileSupported) {
            return MultiAccountDiagnosticReport(
                totalRamMb = safeTotal,
                availableRamMb = safeAvail,
                cpuCores = safeCores,
                isLowRamDevice = isLowRamDevice,
                isLowMemoryNow = isLowMemoryNow,
                multiProfileSupported = false,
                activeIsolatedWebViews = activeIsolatedWebViews,
                recommendedMaxParallel = 1,
                capacityLevel = MultiCapacityLevel.ISOLATION_UNAVAILABLE,
                isolationLabel = "Isolation non supportée",
                adviceMessage = "Ce moteur WebView ne sépare pas plusieurs profils : mettez à jour Android System WebView ou utilisez 1 seul compte.",
            )
        }

        val (maxParallel, level, advice) = when {
            isLowRamDevice || isLowMemoryNow || safeTotal < 2_800 || safeAvail < 750 -> Triple(
                1,
                MultiCapacityLevel.LIMITED,
                "Mémoire faible détectée : conseillé de lancer 1 navigateur à la fois pour éviter les fermetures.",
            )
            safeTotal >= 5_800 && safeAvail >= 1_800 && safeCores >= 6 -> Triple(
                3,
                MultiCapacityLevel.OPTIMAL,
                "Bonne marge mémoire : jusqu'à 3 navigateurs isolés en parallèle.",
            )
            else -> Triple(
                2,
                MultiCapacityLevel.MODERATE,
                "Capacité standard : conseillé jusqu'à 2 navigateurs isolés en parallèle.",
            )
        }

        return MultiAccountDiagnosticReport(
            totalRamMb = safeTotal,
            availableRamMb = safeAvail,
            cpuCores = safeCores,
            isLowRamDevice = isLowRamDevice,
            isLowMemoryNow = isLowMemoryNow,
            multiProfileSupported = true,
            activeIsolatedWebViews = activeIsolatedWebViews,
            recommendedMaxParallel = maxParallel,
            capacityLevel = level,
            isolationLabel = "Profils isolés actifs",
            adviceMessage = advice,
        )
    }
}
