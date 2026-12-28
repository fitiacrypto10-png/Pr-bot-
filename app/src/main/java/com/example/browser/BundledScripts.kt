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
        BundledScriptMeta("auto_select.js", "PR · Sélectionner tâche", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_panel.js", "PR · Analyser fiche", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_start.js", "PR · Commencer", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_link.js", "PR · Extraire lien IG", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_verify.js", "PR · Vérifier tâche", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_stats.js", "PR · Lire statistiques", ScriptTarget.PR_SOCIAL, true),
        BundledScriptMeta("auto_ig_follow.js", "IG · Suivre profil", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("auto_ig_state.js", "IG · État abonnement", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("auto_ig_warmup.js", "IG · Défilement anti-ban", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("ig_like.js", "IG · J'aime post", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("ig_like_state.js", "IG · État j'aime", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("ig_whoami.js", "IG · Identifier compte", ScriptTarget.INSTAGRAM, true),
        BundledScriptMeta("tt_follow.js", "TT · Suivre profil", ScriptTarget.TIKTOK, true),
        BundledScriptMeta("tt_state.js", "TT · État abonnement", ScriptTarget.TIKTOK, true),
        BundledScriptMeta("tt_like.js", "TT · J'aime vidéo", ScriptTarget.TIKTOK, true),
        BundledScriptMeta("tt_like_state.js", "TT · État j'aime", ScriptTarget.TIKTOK, true),
        BundledScriptMeta("tt_whoami.js", "TT · Identifier compte", ScriptTarget.TIKTOK, true),
        BundledScriptMeta("scan.js", "Outil · Scanner liens IG", ScriptTarget.BOTH, true),
        BundledScriptMeta("diagnose.js", "Outil · Diagnostic DOM", ScriptTarget.BOTH, true),
        BundledScriptMeta("stealth.js", "Option · stealth.js (manuel)", ScriptTarget.BOTH, true),
    )

    fun loadSource(context: Context, filename: String): String {
        return context.assets.open("scripts/$filename").bufferedReader().use { it.readText() }
    }

    suspend fun syncMissingBundledScripts(context: Context, dao: AppDao) {
        val prefs = context.getSharedPreferences("pr_sry_bundled_sync", Context.MODE_PRIVATE)
        val needsFullSyncAndEnable = !prefs.getBoolean("synced_all_active_v11", false)
        val existing = dao.getAllScripts()
        val existingByName = existing.associateBy { it.name }

        for (meta in all) {
            val code = try {
                loadSource(context, meta.filename)
            } catch (_: Exception) {
                continue
            }
            val prev = existingByName[meta.displayName]
            if (prev == null) {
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
            } else if (needsFullSyncAndEnable) {
                dao.updateScript(
                    prev.copy(
                        code = code,
                        targetSite = meta.target.storageKey,
                        isEnabled = true,
                    )
                )
            }
        }
        if (needsFullSyncAndEnable) {
            prefs.edit().putBoolean("synced_all_active_v11", true).apply()
        }
    }
}
