package com.yanis.arc.brain

/**
 * Scénarios multi-actions de YANIS.
 *
 * Un scénario n'est JAMAIS exécuté sans que l'utilisateur ait entendu ce qui
 * va se passer. Les étapes ne sont pas du texte libre : ce sont des appels
 * d'outils connus, donc vérifiables et réversibles.
 */
data class ScenarioStep(
    val tool: String,
    val args: Map<String, Any>,
    val label: String
)

data class Scenario(
    val id: String,
    val title: String,
    val steps: List<ScenarioStep>,
    /** true = confirmation obligatoire avant exécution. */
    val sensitive: Boolean = true
) {
    /** La proposition vient des étapes réellement exécutées, sans action cachée. */
    val proposal: String
        get() = "Je propose : " + steps.joinToString(", ") { it.label } + ". Je le fais ?"
}

object ScenarioEngine {

    val all: List<Scenario> = listOf(
        Scenario(
            id = "focus",
            title = "Concentration",
            steps = listOf(
                ScenarioStep("set_dnd", mapOf("enabled" to true), "Activer Ne pas déranger"),
                ScenarioStep("set_brightness", mapOf("percent" to 35), "Luminosité à 35 %"),
                ScenarioStep("media", mapOf("action" to "pause"), "Mettre la musique en pause")
            )
        ),
        Scenario(
            id = "work",
            title = "Départ au travail",
            steps = listOf(
                ScenarioStep("set_dnd", mapOf("enabled" to true), "Activer Ne pas déranger"),
                ScenarioStep("set_brightness", mapOf("percent" to 45), "Luminosité à 45 %"),
                ScenarioStep("open_app", mapOf("app" to "Maps"), "Ouvrir la navigation")
            )
        ),
        Scenario(
            id = "sleep",
            title = "Sommeil",
            steps = listOf(
                ScenarioStep("set_brightness", mapOf("percent" to 5), "Luminosité au minimum"),
                ScenarioStep("set_dnd", mapOf("enabled" to true), "Activer Ne pas déranger"),
                ScenarioStep("media", mapOf("action" to "pause"), "Couper la musique")
            )
        ),
        Scenario(
            id = "relax",
            title = "Calme",
            steps = listOf(
                ScenarioStep("set_brightness", mapOf("percent" to 25), "Luminosité à 25 %"),
                ScenarioStep("set_dnd", mapOf("enabled" to true), "Activer Ne pas déranger")
            )
        ),
        Scenario(
            id = "evening",
            title = "Soirée",
            steps = listOf(
                ScenarioStep("open_app", mapOf("app" to "Spotify"), "Ouvrir Spotify"),
                ScenarioStep("set_volume", mapOf("percent" to 55), "Volume à 55 %"),
                ScenarioStep("set_brightness", mapOf("percent" to 60), "Luminosité à 60 %")
            )
        )
    )

    fun get(id: String): Scenario? = all.firstOrNull { it.id == id }

    fun detect(text: String): Scenario? {
        val id = FrenchNlu.detectScenario(text) ?: return null
        return get(id)
    }
}
