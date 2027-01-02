package com.yanis.arc.brain

import android.content.Context
import com.yanis.arc.control.ActionResult
import com.yanis.arc.control.AndroidController
import org.json.JSONObject

/**
 * Le SEUL passage entre l'intelligence et le téléphone.
 *
 * Toute demande du modèle est traduite ici en une méthode de
 * [AndroidController]. Les noms d'outils inconnus sont rejetés, les
 * arguments sont bornés, et chaque appel renvoie un [ActionResult] vérifié.
 *
 * Conséquence : même si le modèle produisait une instruction malveillante ou
 * fantaisiste, il ne pourrait déclencher que l'une de ces actions connues.
 */
class ToolBridge(
    private val controller: AndroidController,
    private val memory: MemoryStore,
    private val context: Context
) {

    /** Accès direct pour les actions à confirmer vocalement. */
    val phone: AndroidController get() = controller

    /** Branché par l'interface : ferme les panneaux et renvoie true si quelque chose s'est fermé. */
    var onClosePanels: (() -> Boolean)? = null

    /** Branché par l'interface : ouvre l'écran de réglages de YANIS. */
    var onOpenSettings: (() -> Unit)? = null

    private val limits = mapOf(
        "wifi" to "Android interdit depuis la version 10 à une application ordinaire d'activer " +
                "ou de couper le Wi-Fi. Je peux ouvrir le panneau officiel, où un seul geste suffit.",
        "bluetooth" to "La bascule du Bluetooth est réservée au système depuis Android 13. " +
                "Je peux ouvrir les réglages Bluetooth ; l'interrupteur reste à vous.",
        "fermer_app" to "Android n'autorise pas une application à fermer une autre application. " +
                "Je peux revenir à l'accueil, ou ouvrir les réglages de l'application concernée.",
        "arret_telephone" to "Éteindre ou redémarrer complètement le téléphone exige un accès " +
                "système ou root. Sans ces privilèges, ce n'est pas réalisable : je peux en revanche " +
                "verrouiller l'écran et l'éteindre immédiatement.",
        "accessibilite" to "Les services d'accessibilité permettraient de simuler les boutons Retour, " +
                "Accueil et Récents dans toutes les applications. C'est puissant mais intrusif : " +
                "je ne l'active pas par défaut et je ne l'utilise pas pour contourner les protections d'Android.",
        "mot_activation" to "L'écoute permanente du mot « Yanis » exige un service de premier plan " +
                "avec le microphone actif en continu : cela vide la batterie et Android peut " +
                "interrompre l'écoute. Je propose à la place un accès immédiat : le bouton vocal " +
                "de mon interface et un raccourci d'application.",
        "ecran_verrouillage" to "Remplacer complètement l'écran de verrouillage de Samsung n'est pas " +
                "possible sans privilèges système. Mon interface peut s'afficher par-dessus et " +
                "devenir l'écran d'accueil, ce qui va très loin sans être intrusif.",
        "capture_ecran" to "La capture d'écran n'est pas accessible à une application ordinaire.",
        "defaut" to "Cette action n'est pas disponible pour une application Android ordinaire, " +
                "et je ne veux pas vous faire croire le contraire."
    )

    /**
     * v54 : toute action passe par ici et laisse une trace dans le journal,
     * y compris les échecs. C'est ce qui permet à « qu'est-ce que tu as fait
     * aujourd'hui ? » de répondre avec des faits, pas avec une impression.
     */
    fun execute(name: String, args: JSONObject): ActionResult {
        val result = dispatch(name, args)
        runCatching {
            com.yanis.arc.data.ActivityLog.record(context, name, result.spoken, result.ok)
        }
        return result
    }

    /** Fonctions récentes, écrites pour Gemini et partagées avec le moteur de secours : une seule version du code. */
    private val shared by lazy { com.yanis.arc.voice.gemini.AndroidGeminiToolHost(context, this) }

    private fun sharedTool(name: String, args: JSONObject): ActionResult {
        val out = shared.execute(name, args)
        // Le moteur de secours lit le résultat tel quel : les consignes destinées à Gemini n'en font pas partie.
        val spoken = SpokenClean.of(if (name == "page_do" || name == "project_do") out.message.replace(Regex(" (Dis-le|S'il demandait).*"), "") else out.message)
        if (name == "page_do" && out.ok) out.later?.let { open -> android.os.Handler(android.os.Looper.getMainLooper()).post { open() } }
        val action = args.optString("action")
        val info = when (name) {
            "mode_do" -> action == "here"
            "watch_access" -> false
            "alert_do" -> action !in setOf("mute", "unmute", "done")
            "task_do" -> action == "status" || action == "result"
            else -> true
        }
        return if (out.ok) ActionResult.done(spoken, out.message, verified = true, isInfoOnly = info)
        else ActionResult.failed(spoken, out.message)
    }

    private fun dispatch(name: String, args: JSONObject): ActionResult = when (name) {

        "voice_engine" -> {
            // Cette réponse passe par le moteur de secours : le dire, avec la raison, au lieu de laisser croire que c'est Gemini.
            val store = com.yanis.arc.voice.gemini.GeminiRelayStore
            val why = when {
                store.loadApiKey(context) != null -> "Votre clé Gemini est bien là : touchez YANIS et parlez-moi pour avoir Gemini."
                store.hasStoredKey(context) -> "Votre clé Gemini est illisible sur ce téléphone : ressaisissez-la dans les réglages."
                else -> "Aucune clé Gemini n'est enregistrée : ajoutez-la dans les réglages."
            }
            ActionResult.done("Là, c'est le moteur de secours qui vous répond, pas Gemini. $why", "moteur de secours", verified = true)
        }
        "forget_chat" -> ActionResult.done(com.yanis.arc.data.ConversationLog.clear(context), "fil effacé", verified = true)
        "project_do" -> if (args.optString("action") in setOf("status", "show", "hide")) sharedTool(name, args)
            else ActionResult.failed("Avec le moteur de secours, je peux seulement dire où en est votre projet. Pour envoyer une demande, parlez-moi avec Gemini.", "project_do")
        "ask_claude", "page_do", "life_do", "place_do", "gesture_do", "agenda_free", "meal_plan", "leave_by", "mode_do", "alert_do", "task_do", "morning_brief", "what_happened", "watch_access" -> sharedTool(name, args)

        "open_app" -> controller.openApp(args.optString("app", ""))
        "list_apps" -> controller.listApps()
        "recent_apps" -> controller.recentApps()
        "go_home" -> controller.goHome()
        "close_window" -> {
            val closed = onClosePanels?.invoke() ?: false
            controller.closeWindow(closed)
        }
        "open_settings" -> controller.openSettings(args.optString("section", "apps"))
        "wifi_panel" -> controller.wifiPanel()
        "bluetooth_panel" -> controller.bluetoothPanel(
            if (args.has("enable")) args.optBoolean("enable") else null
        )
        "set_brightness" -> controller.setBrightness(args.optInt("percent", 40))
        "adjust_brightness" -> {
            val delta = args.optInt("delta", -20)
            val current = controller.currentBrightness() ?: 50
            controller.setBrightness(current + delta)
        }
        "set_volume" -> controller.setVolume(args.optInt("percent", 50))
        "adjust_volume" -> controller.adjustVolume(args.optInt("delta", 2))
        "mute" -> controller.mute()
        "set_dnd" -> controller.setDnd(args.optBoolean("enabled", true))
        "lock_device" -> controller.lockDevice()
        "torch" -> controller.setTorch(args.optBoolean("on", true))
        "media" -> controller.media(args.optString("action", "play"))
        "set_alarm" -> controller.setAlarm(
            args.optInt("hour", 7), args.optInt("minute", 0)
        )
        "open_url" -> controller.openUrl(args.optString("url", ""))
        "web_search" -> controller.webSearch(args.optString("query", ""))
        "get_weather" -> com.yanis.arc.control.LiveInfoClient.weather(
            context, args.optString("city", "")
        )
        "live_web_answer" -> com.yanis.arc.control.LiveInfoClient.liveWebAnswer(
            context, args.optString("query", "")
        )
        "device_status" -> controller.deviceStatus()
        "set_timer" -> controller.setTimer(
            args.optInt("minutes", 5), args.optString("label", "")
        )
        "cancel_timer" -> controller.cancelTimer()
        "timer_status" -> controller.timerStatus()
        "start_stopwatch" -> controller.startStopwatch()
        "stop_stopwatch" -> controller.stopStopwatch()
        "stopwatch_status" -> controller.stopwatchStatus()
        "navigate_to" -> controller.navigateTo(args.optString("destination", ""))
        "dial" -> controller.dial(args.optString("target", ""))
        "compose_sms" -> controller.composeSms(
            args.optString("target", ""), args.optString("text", "")
        )
        "message_app" -> controller.messageApp(
            args.optString("app", ""), args.optString("target", ""), args.optString("text", "")
        )
        "web_site" -> controller.webSite(args.optString("site", ""), args.optString("query", ""), args.optString("browser", ""))
        "app_search" -> controller.appSearch(args.optString("app", ""), args.optString("query", ""))
        "camera_photo" -> controller.openCamera(video = false)
        "camera_video" -> controller.openCamera(video = true)
        "calendar_next" -> controller.calendarNext(args.optInt("days", 7))
        "play_search" -> controller.playSearch(args.optString("query", ""))
        "read_notifications" -> controller.readNotifications(
            args.optInt("limit", 4),
            args.optString("app", "").ifBlank { null }
        )
        "clear_notifications" -> controller.clearNotifications(
            args.optString("app", "").ifBlank { null }
        )
        "reply_notification" -> controller.replyNotification(
            args.optString("who", ""), args.optString("text", "")
        )
        "notif_filter" -> controller.setNotificationFilter(
            args.optString("app", "").ifBlank { null }
        )
        "add_routine" -> controller.addRoutine(
            args.optString("trigger", "charger"),
            args.optString("scenario", "focus"),
            args.optInt("hour", 22),
            args.optInt("minute", 0)
        )
        "list_routines" -> controller.listRoutines()
        "routine_status" -> controller.routinesStatus()
        "remove_routine" -> controller.removeRoutine(args.optString("query", ""))
        "journal_today" -> controller.journalToday()
        "undo_last" -> controller.undoLast()
        "add_note" -> controller.addNote(args.optString("text", ""))
        "list_notes" -> controller.listNotes()
        "remind_in" -> controller.remindIn(
            args.optInt("minutes", 10), args.optString("text", "")
        )
        "list_reminders" -> controller.listReminders()
        "cancel_reminders" -> controller.cancelReminders(args.optString("query", ""))
        "spoken_alarm" -> controller.spokenAlarm(
            args.optInt("hour", 7), args.optInt("minute", 0)
        )
        "driving_mode" -> controller.drivingMode(args.optBoolean("on", true))
        "export_settings" -> controller.exportSettings()
        "send_watch_card" -> {
            val (ok, msg) = com.yanis.arc.watch.GearWatchBridge.postWatchCard(context)
            if (ok) ActionResult.done(msg, "GearWatchBridge.postWatchCard", verified = true)
            else ActionResult.failed(msg, "GearWatchBridge.postWatchCard")
        }
        "remember_preference" -> rememberPreference(args)
        "recall_preferences" -> recallPreferences()
        "run_scenario" -> runScenario(args.optString("scenario", ""))
        "explain_limitation" -> explain(args.optString("topic", "defaut"))
        "handisport_record" -> com.yanis.arc.control.HandisportBridge.recordResult(
            ctx = context,
            athlete = args.optString("athlete", ""),
            discipline = args.optString("discipline", ""),
            values = args.optString("values", ""),
            dcChargeKg = args.optString("dc_charge_kg", ""),
            dcNote = args.optString("dc_note", ""),
            poidsKg = args.optString("poids_kg", ""),
            lieu = args.optString("lieu", ""),
            type = args.optString("type", ""),
            comment = args.optString("comment", ""),
            rawText = args.optString("raw_text", "")
        )
        "handisport_query" -> com.yanis.arc.control.HandisportBridge.query(
            ctx = context,
            athlete = args.optString("athlete", ""),
            discipline = args.optString("discipline", "")
        )
        "handisport_training" -> com.yanis.arc.control.HandisportBridge.createSession(
            ctx = context,
            nbJeunes = if (args.has("nb_jeunes")) args.optInt("nb_jeunes", 5) else null,
            disciplines = args.optString("disciplines", ""),
            rawText = args.optString("raw_text", "")
        )
        "handisport_open" -> com.yanis.arc.control.HandisportBridge.openAppOrSheet(
            ctx = context,
            athlete = args.optString("athlete", ""),
            view = args.optString("view", "")
        )
        "handisport_undo" -> com.yanis.arc.control.HandisportBridge.undoLast(context)
        "sport_status" -> com.yanis.arc.control.SportBridge.status(context)
        "sport_coach" -> if (args.optString("action") in setOf("read", "set", "keep", "light", "undo", "build")) sharedTool(name, args)
            else ActionResult.failed("Pour ça, parlez-moi avec Gemini, ou répondez dans Fitness, page Mon coach.", "sport_coach")
        "sport_do" -> if (args.optString("action").trim().equals("postpone", true)) sharedTool(name, args) else com.yanis.arc.control.SportBridge.run(
            ctx = context,
            action = args.optString("action", "").trim().lowercase().take(10),
            page = args.optString("page", "").take(40),
            text = args.optString("text", "").take(300)
        )

        else -> ActionResult.failed(
            spoken = "Cette action n'existe pas dans mon registre, je ne l'exécute pas.",
            technical = "Outil inconnu refusé : $name"
        )
    }

    /** Exécution d'une étape de scénario (déjà validée par l'utilisateur). */
    fun executeStep(step: ScenarioStep): ActionResult {
        val args = JSONObject()
        for ((k, v) in step.args) args.put(k, v)
        return execute(step.tool, args)
    }

    private fun runScenario(id: String): ActionResult {
        val scenario = ScenarioEngine.get(id)
            ?: return ActionResult.failed(
                "Je ne connais pas ce scénario.",
                "id inconnu : $id"
            )
        // Ici le scénario est exécuté : la confirmation a été recueillie en amont
        // par le cerveau, qui n'appelle l'outil qu'après un « oui » explicite.
        val results = scenario.steps.map { executeStep(it) }
        val failures = results.filter { !it.ok }
        val okCount = results.count { it.ok }
        val spoken = buildString {
            if (failures.isEmpty()) append("Scénario terminé : $okCount action${if (okCount > 1) "s" else ""} sur ${results.size}.")
            else append("Scénario incomplet : $okCount action${if (okCount > 1) "s" else ""} réussie${if (okCount > 1) "s" else ""} sur ${results.size}.")
            if (failures.isNotEmpty()) {
                append(" ")
                append(failures.joinToString(" ") { it.spoken })
            }
        }
        return ActionResult(
            ok = failures.isEmpty(),
            spoken = spoken,
            technical = results.joinToString(" | ") { "${it.ok}:${it.technical}" },
            verified = failures.isEmpty() && results.all { it.verified }
        )
    }

    private fun rememberPreference(args: JSONObject): ActionResult {
        val raw = args.optString("raw", "")
        val key = args.optString("key", "")
        val value = args.optString("value", "")
        val finalKey = key.ifBlank {
            raw.split(" ").take(2).joinToString(" ").ifBlank { "preference" }
        }
        val finalValue = value.ifBlank { raw }
        if (finalValue.isBlank()) {
            return ActionResult.failed("Je n'ai rien à mémoriser.")
        }
        memory.remember(finalKey, finalValue)
        return ActionResult.done(
            spoken = "C'est noté.",
            technical = "memory[$finalKey] = ${finalValue.take(80)}",
            verified = true
        )
    }

    private fun recallPreferences(): ActionResult {
        val all = memory.all()
        if (all.isEmpty()) {
            return ActionResult.done("Je n'ai rien mémorisé pour l'instant.", "mémoire vide", true)
        }
        val text = all.entries.joinToString(", ") { "${it.key} : ${it.value}" }
        return ActionResult.done(
            spoken = MemorySpeech.format(all),
            technical = "mémoire = $text",
            verified = true
        )
    }

    private fun explain(topic: String): ActionResult {
        val key = topic.lowercase().trim()
        val message = limits[key] ?: limits.entries.firstOrNull { key.contains(it.key) }?.value
            ?: limits["defaut"]!!
        return ActionResult.done(spoken = message, technical = "limite expliquée : $topic", verified = true)
    }

    /** Utilisé par l'écran de réglages : quelles limites sont documentées. */
    fun documentedLimits(): Map<String, String> = limits
}
