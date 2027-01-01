package com.example.multiprocess

import android.os.Build

data class OemBackgroundGuide(
    val brandTitle: String,
    val steps: List<String>,
)

/**
 * Provides manufacturer-specific steps so aggressive Android skins do not kill
 * the isolated :wb1–:wb4 processes when the screen turns off.
 */
object BackgroundGuide {

    fun forCurrentDevice(): OemBackgroundGuide = forManufacturer(Build.MANUFACTURER)

    fun forManufacturer(rawManufacturer: String?): OemBackgroundGuide {
        val m = rawManufacturer.orEmpty().lowercase().trim()
        return when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> OemBackgroundGuide(
                brandTitle = "Xiaomi / Redmi / POCO (MIUI · HyperOS)",
                steps = listOf(
                    "Activez « Démarrage automatique » dans Paramètres → Applications → PR SRY.",
                    "Batterie → choisissez « Aucune restriction ».",
                    "Dans les applis récentes, maintenez PR SRY puis appuyez sur le cadenas pour le verrouiller.",
                ),
            )
            m.contains("huawei") || m.contains("honor") -> OemBackgroundGuide(
                brandTitle = "Huawei / Honor (EMUI · MagicOS)",
                steps = listOf(
                    "Paramètres → Batterie → Lancement d'applications → PR SRY en mode Manuel.",
                    "Activez les 3 options : Lancement auto, Lancement secondaire et Exécution en arrière-plan.",
                ),
            )
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> OemBackgroundGuide(
                brandTitle = "Oppo / Realme / OnePlus (ColorOS · OxygenOS)",
                steps = listOf(
                    "Paramètres → Applications → PR SRY → Utilisation de la batterie.",
                    "Activez « Autoriser l'activité en arrière-plan » et « Démarrage automatique ».",
                    "Verrouillez PR SRY dans le gestionnaire de tâches récentes.",
                ),
            )
            m.contains("vivo") || m.contains("iqoo") -> OemBackgroundGuide(
                brandTitle = "Vivo / iQOO (Funtouch OS)",
                steps = listOf(
                    "Paramètres → Batterie → Consommation d'énergie en arrière-plan → autorisez PR SRY.",
                    "Activez le démarrage automatique dans Gestionnaire i → Gestion des applications.",
                ),
            )
            m.contains("samsung") -> OemBackgroundGuide(
                brandTitle = "Samsung (One UI)",
                steps = listOf(
                    "Paramètres → Applications → PR SRY → Batterie → sélectionnez « Non restreinte ».",
                    "Entretien de l'appareil → Batterie → Limites d'utilisation : ajoutez PR SRY aux applis jamais en veille.",
                ),
            )
            else -> OemBackgroundGuide(
                brandTitle = "Android standard",
                steps = listOf(
                    "Paramètres → Applications → PR SRY → Batterie → choisissez « Sans restriction ».",
                    "Autorisez l'affichage par-dessus d'autres applications pour maintenir les WebViews actives en arrière-plan.",
                ),
            )
        }
    }
}
