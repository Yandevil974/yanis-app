package com.yanis.arc.accessibility

/** Diagnostic temporaire : uniquement des indicateurs oui/non, jamais du contenu de page. */
data class ArenaFieldTrace(
    var click: Boolean = false,
    var editableClick: Boolean = false,
    var inputFocus: Boolean = false,
    var focusSupportsText: Boolean = false,
    var focusMatchesClick: Boolean = false,
    var recognizedHint: Boolean = false,
    var scanLimit: Boolean = false,
    var block: Char = '-',
    var exactPlaceholder: Boolean = false,
    // Dernière analyse réussie de la page Arena, nombres plafonnés à « 2 ou plus ».
    var editableCount: Int = 0,
    var actionCount: Int = 0,
    var filledCount: Int = 0,
    var promptCount: Int = 0,
    var editablePromptCount: Int = 0,
    var sendCount: Int = 0,
    var unlabeledNearbyCount: Int = 0,
    var sendScanCompleted: Boolean = false
) {
    fun code(): String {
        fun b(value: Boolean) = if (value) "1" else "0"
        return "C${b(click)} E${b(editableClick)} F${b(inputFocus)} T${b(focusSupportsText)} M${b(focusMatchesClick)} H${b(recognizedHint)} L${b(scanLimit)} X$block K${b(exactPlaceholder)}"
    }

    private fun capped(value: Int) = value.coerceIn(0, 2)

    /** Chiffres uniquement : aucun texte, nom, URL ni identifiant de page. */
    fun fieldDetails(): String = "E${capped(editableCount)} A${capped(actionCount)} " +
        "N${capped(filledCount)} H${capped(promptCount)} P${capped(editablePromptCount)} " +
        "X$block L${if (scanLimit) 1 else 0}"

    fun sendDetails(): String = if (!sendScanCompleted) "S- U- L-" else
        "S${capped(sendCount)} U${capped(unlabeledNearbyCount)} L${if (scanLimit) 1 else 0}"
}
