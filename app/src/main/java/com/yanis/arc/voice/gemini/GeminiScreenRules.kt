package com.yanis.arc.voice.gemini

import java.text.Normalizer

/** Règles pures (sans Android) pour le contrôle de l'écran : quelles applis sont interdites, quels clics exigent un « oui ». */
object GeminiScreenRules {
    private val blockedParts = listOf(
        "bank", "banq", "wallet", "authenticator", "password", "passwd", "vault", "securefolder", "knox",
        "bitpay", "banxo", "paypal", "revolut", "boursorama", "creditagricole", "bnpparibas", "societegenerale",
        "samsungpass", "spay", "permissioncontroller", "packageinstaller", "com.android.settings", "com.android.vending",
        "com.yanis.arc", "fatsecret", "lastpass", "bitwarden", "keepass", "1password", "sfr.mobile", "mysfr"
    )

    fun isBlockedPackage(pkg: String?): Boolean {
        val p = pkg?.lowercase().orEmpty()
        return p.isEmpty() || blockedParts.any { it in p }
    }

    private fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    private val risky = listOf(
        "envoyer", "send", "submit", "poster", "publier", "post", "partager", "share", "payer", "pay", "acheter", "buy",
        "commander", "order", "reserver", "book", "confirmer", "confirm", "valider", "validate", "supprimer", "delete",
        "effacer", "retirer", "remove", "virement", "transfer", "transferer", "accepter", "accept", "autoriser", "allow",
        "installer", "install", "abonner", "subscribe", "s'inscrire", "inscription", "sign up", "connexion", "se connecter",
        "log in", "login", "ok", "oui", "yes", "continuer", "continue", "suivant", "next", "terminer", "finish", "appeler",
        "call", "demarrer", "start", "activer", "enable", "desactiver", "disable", "bloquer", "block", "signaler", "report",
        "quitter", "leave", "deconnexion", "log out", "logout", "reinitialiser", "reset", "formater", "format"
    )

    /** Un clic sur ces libellés (ou contenant ces mots) demande un « oui » prononcé à voix haute. */
    fun needsConfirmation(label: String): Boolean {
        val l = norm(label)
        if (l.isEmpty()) return true
        val words = l.split(Regex("[^a-z0-9']+")).filter { it.isNotEmpty() }
        return risky.any { r -> if (r.contains(' ')) l.contains(r) else r in words }
    }

    /** Texte d'un élément pour l'oral : court, sans retours à la ligne, jamais de contenu de champ mot de passe. */
    fun clean(label: String, max: Int = 60): String =
        label.replace(Regex("\\s+"), " ").trim().take(max)
}
