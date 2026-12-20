package com.yanis.arc.control

/**
 * Résultat HONNÊTE d'une action demandée à YANIS.
 *
 * Règle absolue : on ne dit jamais « c'est fait » sans preuve.
 *  - ok = true        -> l'action a réellement été exécutée
 *  - verified = true  -> on a RELU l'état après l'action pour confirmer
 *  - needsUserAction  -> Android exige une autorisation / un geste manuel
 *
 * [spoken] est la phrase que YANIS prononce (français naturel, courte).
 * [technical] est la raison technique exacte, pour le journal de bord.
 */
data class ActionResult(
    val ok: Boolean,
    val spoken: String,
    val technical: String = "",
    val verified: Boolean = false,
    val needsUserAction: Boolean = false,
    val permissionLabel: String? = null,
    val isInfoOnly: Boolean = false
) {
    companion object {
        fun done(
            spoken: String,
            technical: String = "",
            verified: Boolean = false,
            isInfoOnly: Boolean = false
        ) = ActionResult(
            ok = true,
            spoken = spoken,
            technical = technical,
            verified = verified,
            isInfoOnly = isInfoOnly
        )

        fun rejected(spoken: String, technical: String = "") =
            ActionResult(ok = false, spoken = spoken, technical = technical, needsUserAction = true)

        fun failed(spoken: String, technical: String = "") =
            ActionResult(ok = false, spoken = spoken, technical = technical)
    }
}
