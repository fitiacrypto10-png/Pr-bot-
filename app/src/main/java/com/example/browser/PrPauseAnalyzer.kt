package com.example.browser

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single captured PR.SOCIAL pause banner event for empirical analysis of
 * PR.SOCIAL's rate-limiting and pause trigger rules.
 */
data class PrPauseEvent(
    val index: Int,
    val timestampMs: Long,
    val tasksSinceLastPause: Int,
    val totalSessionTasks: Int,
    val todayCountAtPause: Int?,
    val lastHourCountAtPause: Int?,
    val elapsedSinceLastEventMinutes: Int,
    val reportedDurationSeconds: Int,
    val durationText: String,
    val durationSource: String,
    val bufferedWaitSeconds: Int,
    val scope: String,
    val rawHint: String,
    val wasCycleArmed: Boolean,
    val cycleNumber: Int,
) {
    fun scopeLabelFr(): String = when (scope) {
        "follow" -> "Abonnements"
        "like" -> "J'aime"
        else -> "Toutes tâches"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("index", index)
        put("timestampMs", timestampMs)
        put("tasksSinceLastPause", tasksSinceLastPause)
        put("totalSessionTasks", totalSessionTasks)
        if (todayCountAtPause != null) put("todayCountAtPause", todayCountAtPause)
        if (lastHourCountAtPause != null) put("lastHourCountAtPause", lastHourCountAtPause)
        put("elapsedSinceLastEventMinutes", elapsedSinceLastEventMinutes)
        put("reportedDurationSeconds", reportedDurationSeconds)
        put("durationText", durationText)
        put("durationSource", durationSource)
        put("bufferedWaitSeconds", bufferedWaitSeconds)
        put("scope", scope)
        put("rawHint", rawHint)
        put("wasCycleArmed", wasCycleArmed)
        put("cycleNumber", cycleNumber)
    }

    companion object {
        fun fromJson(obj: JSONObject): PrPauseEvent = PrPauseEvent(
            index = obj.optInt("index", 1),
            timestampMs = obj.optLong("timestampMs", 0L),
            tasksSinceLastPause = obj.optInt("tasksSinceLastPause", 0),
            totalSessionTasks = obj.optInt("totalSessionTasks", 0),
            todayCountAtPause = if (obj.has("todayCountAtPause")) obj.optInt("todayCountAtPause") else null,
            lastHourCountAtPause = if (obj.has("lastHourCountAtPause")) obj.optInt("lastHourCountAtPause") else null,
            elapsedSinceLastEventMinutes = obj.optInt("elapsedSinceLastEventMinutes", 0),
            reportedDurationSeconds = obj.optInt("reportedDurationSeconds", 0),
            durationText = obj.optString("durationText", ""),
            durationSource = obj.optString("durationSource", "fallback"),
            bufferedWaitSeconds = obj.optInt("bufferedWaitSeconds", 0),
            scope = obj.optString("scope", "all"),
            rawHint = obj.optString("rawHint", ""),
            wasCycleArmed = obj.optBoolean("wasCycleArmed", false),
            cycleNumber = obj.optInt("cycleNumber", 0),
        )
    }
}

/**
 * Aggregated analysis summary of observed PR.SOCIAL pauses across test runs.
 */
data class PrPauseAnalysisSummary(
    val events: List<PrPauseEvent> = emptyList(),
    val maxTasksWithoutPause: Int = 0,
    val cyclesExtendedBeyond50: Int = 0,
    val midPausesExecuted: Int = 0,
    val lastSessionStartMs: Long = 0L,
) {
    val totalPauses: Int
        get() = events.size

    val averageTasksBeforePause: Double?
        get() = if (events.isEmpty()) null else events.map { it.tasksSinceLastPause }.average()

    val minTasksBeforePause: Int?
        get() = events.minOfOrNull { it.tasksSinceLastPause }

    val maxTasksBeforePause: Int?
        get() = events.maxOfOrNull { it.tasksSinceLastPause }

    val averageReportedPauseMinutes: Double?
        get() = if (events.isEmpty()) null else events.map { it.reportedDurationSeconds / 60.0 }.average()

    val averageIntervalMinutes: Double?
        get() {
            val valid = events.filter { it.elapsedSinceLastEventMinutes > 0 }
            return if (valid.isEmpty()) null else valid.map { it.elapsedSinceLastEventMinutes }.average()
        }

    val mostCommonScope: String?
        get() = events
            .groupingBy { it.scopeLabelFr() }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

    val microPauseCount: Int
        get() = events.count { it.reportedDurationSeconds <= 120 }

    val observedTasksPerHour: Double?
        get() {
            val withDay = events.filter { it.todayCountAtPause != null && it.timestampMs > 0L }
            if (withDay.size < 2) return null
            val first = withDay.first()
            val last = withDay.last()
            val hours = (last.timestampMs - first.timestampMs) / 3_600_000.0
            val tasks = (last.todayCountAtPause ?: 0) - (first.todayCountAtPause ?: 0)
            return if (hours >= 0.4 && tasks > 0) tasks / hours else null
        }

    fun diagnosticLine(): String = when {
        events.isEmpty() ->
            "Aucune pause PR.SOCIAL détectée pour l'instant. PR SRY tourne par cycles de 45 tâches suivis d'une pause de 25 min."
        events.size == 1 -> {
            val first = events.first()
            "1re pause observée après ${first.tasksSinceLastPause} tâche(s) (${formatDurationShort(first.reportedDurationSeconds)}, source: ${first.durationSource}). Cycle 45 → pause 25 min actif."
        }
        else -> {
            val avgTasks = averageTasksBeforePause ?: 0.0
            val avgMin = averageReportedPauseMinutes ?: 0.0
            val rate = observedTasksPerHour
            val microRatio = microPauseCount.toDouble() / events.size.toDouble()
            val rec = when {
                microRatio >= 0.45 && maxTasksWithoutPause >= 35 ->
                    "Limite glissante 50/60 min confirmée. Le cycle 45 tâches → pause 25 min (5 min scroll IG + 20 min repos) laisse bien respirer la fenêtre."
                avgTasks < 30.0 ->
                    "PR.SOCIAL enchaîne des pauses courtes (moy. ${String.format(Locale.US, "%.1f", avgTasks)} t.) : fenêtre horaire glissante saturée."
                avgTasks <= 52.0 ->
                    "Le cycle de 45 tâches avec pause de 25 min est bien aligné avec le seuil observé."
                else ->
                    "PR.SOCIAL tolère plus de 50 tâches : le cycle de 45 tâches avec pause de 25 min offre une bonne marge anti-ban."
            }
            val ratePart = rate?.let { String.format(Locale.US, " · débit réel %.1f t./h", it) } ?: ""
            String.format(
                Locale.US,
                "Moy. %.1f t. avant pause · durée moy. %.1f min · %d micro-pause(s) ≤ 2 min%s. %s",
                avgTasks,
                avgMin,
                microPauseCount,
                ratePart,
                rec,
            )
        }
    }

    fun buildReportText(): String {
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE)
        return buildString {
            appendLine("=== RAPPORT D'ANALYSE PAUSE PR.SOCIAL ===")
            appendLine("Généré : ${fmt.format(Date())}")
            appendLine("Pauses détectées : $totalPauses (dont $microPauseCount micro-pauses ≤ 2 min)")
            appendLine("Record sans pause : $maxTasksWithoutPause tâche(s)")
            appendLine("Pauses de fin de cycle (25 min) : $midPausesExecuted")
            appendLine("Cycles prolongés > 50 : $cyclesExtendedBeyond50")
            averageTasksBeforePause?.let {
                appendLine(
                    String.format(
                        Locale.US,
                        "Tâches avant pause : moy. %.1f (min %d · max %d)",
                        it,
                        minTasksBeforePause ?: 0,
                        maxTasksBeforePause ?: 0,
                    )
                )
            }
            observedTasksPerHour?.let {
                appendLine(String.format(Locale.US, "Débit réel observé : %.1f tâches/heure", it))
            }
            averageReportedPauseMinutes?.let {
                appendLine(String.format(Locale.US, "Durée moy. pause PR.SOCIAL : %.1f min", it))
            }
            averageIntervalMinutes?.let {
                appendLine(String.format(Locale.US, "Intervalle moy. entre pauses : %.1f min", it))
            }
            mostCommonScope?.let {
                appendLine("Portée la plus fréquente : $it")
            }
            appendLine()
            appendLine("Diagnostic :")
            appendLine(diagnosticLine())

            if (events.isNotEmpty()) {
                appendLine()
                appendLine("--- Historique des pauses ---")
                events.takeLast(MAX_STORED_EVENTS).asReversed().forEach { ev ->
                    val timeLabel = if (ev.timestampMs > 0L) fmt.format(Date(ev.timestampMs)) else "—"
                    val modeTag = if (ev.wasCycleArmed) "Cycle #${ev.cycleNumber}" else "Mode libre"
                    val hourPart = ev.lastHourCountAtPause?.let { " · $it/h" } ?: ""
                    val dayPart = ev.todayCountAtPause?.let { " · $it auj." } ?: ""
                    appendLine(
                        "#${ev.index} [$timeLabel] $modeTag · ${ev.tasksSinceLastPause} tâches (${ev.elapsedSinceLastEventMinutes} min)$dayPart$hourPart"
                    )
                    appendLine(
                        "   Pause: ${ev.durationText} [${ev.durationSource}] -> attente ${formatDurationShort(ev.bufferedWaitSeconds)} · ${ev.scopeLabelFr()}"
                    )
                    if (ev.rawHint.isNotBlank()) {
                        appendLine("   Bannière: \"${ev.rawHint}\"")
                    }
                }
            }
            appendLine("=========================================")
        }.trim()
    }

    fun toJsonString(): String = JSONObject().apply {
        put("maxTasksWithoutPause", maxTasksWithoutPause)
        put("cyclesExtendedBeyond50", cyclesExtendedBeyond50)
        put("midPausesExecuted", midPausesExecuted)
        put("lastSessionStartMs", lastSessionStartMs)
        val arr = JSONArray()
        events.takeLast(MAX_STORED_EVENTS).forEach { arr.put(it.toJson()) }
        put("events", arr)
    }.toString()

    companion object {
        const val MAX_STORED_EVENTS = 25

        fun fromJsonString(raw: String?): PrPauseAnalysisSummary {
            if (raw.isNullOrBlank()) return PrPauseAnalysisSummary()
            return try {
                val obj = JSONObject(raw)
                val arr = obj.optJSONArray("events") ?: JSONArray()
                val list = mutableListOf<PrPauseEvent>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    list.add(PrPauseEvent.fromJson(item))
                }
                PrPauseAnalysisSummary(
                    events = list,
                    maxTasksWithoutPause = obj.optInt("maxTasksWithoutPause", 0),
                    cyclesExtendedBeyond50 = obj.optInt("cyclesExtendedBeyond50", 0),
                    midPausesExecuted = obj.optInt("midPausesExecuted", 0),
                    lastSessionStartMs = obj.optLong("lastSessionStartMs", 0L),
                )
            } catch (_: Exception) {
                PrPauseAnalysisSummary()
            }
        }

        fun formatDurationShort(totalSeconds: Int): String {
            val safe = totalSeconds.coerceAtLeast(0)
            val mins = safe / 60
            val secs = safe % 60
            return if (secs == 0) "${mins} min" else String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
