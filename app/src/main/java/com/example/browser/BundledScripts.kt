package com.example.browser

import android.content.Context
import com.example.data.AppDao
import com.example.data.ScriptEntity
import com.example.domain.ScriptTarget

data class BundledScriptMeta(
    val filename: String,
    val displayName: String,
    val target: ScriptTarget,
    val enabledInQuickBar: Boolean,
)

object BundledScripts {
    val all: List<BundledScriptMeta> = listOf(
        BundledScriptMeta("auto_select.js", "PR · Sélectionner tâche", ScriptTarget.PR_SOCIAL, false),
        BundledScriptMeta("auto_panel.js", "PR · Analyser fiche", ScriptTarget.PR_SOCIAL, false),
        BundledScriptMeta("auto_start.js", "PR · Commencer", ScriptTarget.PR_SOCIAL, false),
        BundledScriptMeta("auto_link.js", "PR · Extraire lien IG", ScriptTarget.PR_SOCIAL, false),
        BundledScriptMeta("auto_verify.js", "PR · Vérifier tâche", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_stats.js", "PR · Lire statistiques", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_ig_follow.js", "IG · Suivre profil", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("auto_ig_state.js", "IG · État abonnement", ScriptTarget.INSTAGRAM, false),
        BundledScriptMeta("ig_like.js", "IG · J'aime post", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("ig_like_state.js", "IG · État j'aime", ScriptTarget.INSTAGRAM, false),
        BundledScriptMeta("ig_whoami.js", "IG · Identifier compte", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("scan.js", "Outil · Scanner liens IG", ScriptTarget.BOTH, true),
        BundledScriptMeta("diagnose.js", "Outil · Diagnostic DOM", ScriptTarget.BOTH, false),
        // Disabled by default and never auto-injected
        BundledScriptMeta("stealth.js", "Option · stealth.js (manuel)", ScriptTarget.BOTH, false),
    )

    fun loadSource(context: Context, filename: String): String {
        return context.assets.open("scripts/$filename").bufferedReader().use { it.readText() }
    }

    suspend fun syncMissingBundledScripts(context: Context, dao: AppDao) {
        val existingNames = dao.getAllScriptNames().toSet()
        for (meta in all) {
            if (existingNames.contains(meta.displayName)) continue
            val code = try {
                loadSource(context, meta.filename)
            } catch (_: Exception) {
                continue
            }
            dao.insertScript(
                ScriptEntity(
                    name = meta.displayName,
                    targetSite = meta.target.storageKey,
                    code = code,
                    isEnabled = meta.enabledInQuickBar,
                    runOnPageLoad = false,
                    delayMs = 0L,
                )
            )
        }
    }
}
