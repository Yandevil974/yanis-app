package com.yanis.arc.voice

import android.content.Context

/**
 * Réglages du mot d'activation, séparés de la configuration du cerveau.
 *
 * Par défaut : DÉSACTIVÉ. C'est un choix assumé — une écoute continue vide la
 * batterie et doit rester un choix explicite de l'utilisateur.
 */
data class WakeSettings(
    val enabled: Boolean = false,
    /** Reconnaissance hors ligne : plus économe et plus privée, parfois moins précise. */
    val preferOffline: Boolean = true,
    /** Continuer à écouter quand l'écran est éteint (gourmand en batterie). */
    val listenWhenScreenOff: Boolean = false,
    /**
     * Écouter aussi quand de la musique joue.
     *
     * DÉSACTIVÉ par défaut (v56) : c'est la cause du « le lecteur se met en
     * pause systématiquement ». Le micro et la musique se disputent l'audio ;
     * tant qu'une musique joue, YANIS laisse le micro libre.
     */
    val listenDuringMusic: Boolean = false,
    /**
     * Sensibilité du mot d'activation (v57) :
     *   0 = stricte (« Yanis » exact), 1 = normale, 2 = large (défaut).
     * Le moteur du téléphone écrit rarement « Yanis » à voix basse ; en large on
     * accepte deux lettres d'écart et les découpages du genre « y a nis ».
     */
    val sensitivity: Int = 2
)

object WakePrefs {

    private const val PREFS = "yanis_wake"

    fun load(context: Context): WakeSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WakeSettings(
            enabled = p.getBoolean("enabled", false),
            preferOffline = p.getBoolean("prefer_offline", true),
            listenWhenScreenOff = p.getBoolean("screen_off", false),
            listenDuringMusic = p.getBoolean("during_music", false),
            sensitivity = p.getInt("sensitivity", 2)
        )
    }

    fun save(context: Context, settings: WakeSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", settings.enabled)
            .putBoolean("prefer_offline", settings.preferOffline)
            .putBoolean("screen_off", settings.listenWhenScreenOff)
            .putBoolean("during_music", settings.listenDuringMusic)
            .putInt("sensitivity", settings.sensitivity)
            .apply()
    }

    fun enabled(context: Context): Boolean = load(context).enabled
}

/**
 * Verrou partagé : une seule session de reconnaissance vocale à la fois.
 * Android n'autorise qu'un SpeechRecognizer actif ; le service de mot
 * d'activation s'efface donc pendant que l'assistant écoute ou parle.
 */
object VoiceBusy {
    @Volatile
    var active: Boolean = false
}
