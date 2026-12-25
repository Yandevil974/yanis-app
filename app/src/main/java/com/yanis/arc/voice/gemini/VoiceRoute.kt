package com.yanis.arc.voice.gemini

import android.media.AudioDeviceInfo

/**
 * Où sort la voix de YANIS. En mode conversation, Android ne choisit pas le Bluetooth tout seul : il faut le demander.
 * CALL : casque, écouteurs, voiture ou enceinte avec micro ; le son et le micro passent par l'appareil.
 * MEDIA : enceinte sans micro ; le son y va comme une musique, le micro reste celui du téléphone.
 */
data class VoiceRoute(val kind: Kind, val port: Port? = null) {
    enum class Kind { SPEAKER, CALL, MEDIA }
    data class Port(val id: Int, val type: Int, val name: String)

    /** Pour le journal de panne : jamais le nom de l'appareil. */
    val label: String get() = when {
        kind == Kind.SPEAKER -> "haut-parleur du téléphone"
        kind == Kind.MEDIA -> "son Bluetooth, micro du téléphone"
        port?.type in WIRED -> "casque filaire"
        else -> "appareil Bluetooth, son et micro"
    }
    val wireless: Boolean get() = kind == Kind.CALL && port?.type in WIRELESS_CALL

    companion object {
        private const val BLE_HEADSET = 26 // AudioDeviceInfo.TYPE_BLE_HEADSET et suivants, Android 12
        private const val BLE_SPEAKER = 27
        private val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET)
        private val WIRELESS_CALL = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID)
        private val WIRELESS_MEDIA = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, BLE_SPEAKER)
        private val watch = Regex("(?i)\\bgear (s\\d?|sport|fit)|watch|montre|\\bband\\b|galaxy fit")

        /** Une montre reliée sait passer des appels : elle ne doit jamais attraper la voix. */
        fun isWatch(name: String): Boolean = watch.containsMatchIn(name)

        /** [calls] : appareils qu'Android accepte pour une conversation. [refused] : déjà essayés sans succès. Pur : testable. */
        fun choose(outputs: List<Port>, calls: List<Port>, refused: Set<Int> = emptySet()): VoiceRoute {
            val usable = calls.filter { it.id !in refused && !isWatch(it.name) }
            usable.firstOrNull { it.type in WIRED }?.let { return VoiceRoute(Kind.CALL, it) }
            val media = outputs.filter { it.type in WIRELESS_MEDIA && !isWatch(it.name) }
            val talk = usable.filter { it.type in WIRELESS_CALL }
            // L'appareil qui sait aussi jouer la musique passe avant un inconnu, qui peut être une montre renommée.
            (talk.firstOrNull { t -> media.any { it.name.equals(t.name, true) } } ?: talk.firstOrNull { it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                ?: talk.firstOrNull()?.takeIf { media.isEmpty() })?.let { return VoiceRoute(Kind.CALL, it) }
            media.firstOrNull()?.let { return VoiceRoute(Kind.MEDIA, it) }
            return VoiceRoute(Kind.SPEAKER)
        }
    }
}
