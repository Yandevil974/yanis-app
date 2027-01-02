package com.yanis.arc.voice.gemini

import com.yanis.arc.data.Improve
import com.yanis.arc.data.Portrait
import org.json.JSONObject

/** Ses remarques et ses méthodes à la voix. Les accès au téléphone sont donnés, pour rejouer de vraies demandes dans les tests. */
class ImproveVoice(private val desk: Desk) {
    interface Desk {
        val now: Long
        val version: String
        fun load(): Improve.State
        fun update(change: (Improve.State) -> Improve.State)
        /** Ce que le téléphone vient d'entendre. */
        fun heard(): String
        /** L'échange d'avant : sa demande et la réponse. */
        fun last(): Pair<String, String>
        fun trace(): String
        /** Envoi à l'atelier, qui demande lui-même son accord ; [sent] seulement si c'est parti. */
        fun workshop(words: String, summary: String, sent: () -> Unit): GeminiToolHost.Outcome
        fun copy(text: String)
        fun ask(summary: String, run: () -> String): GeminiToolHost.Outcome
    }

    private fun yes(m: String) = GeminiToolHost.Outcome(true, m)
    private fun no(m: String) = GeminiToolHost.Outcome(false, m)

    fun run(args: JSONObject): GeminiToolHost.Outcome {
        fun t(k: String) = args.optString(k).trim()
        val s = desk.load()
        return when (t("action").lowercase()) {
            "note" -> {
                val words = t("text").ifEmpty { desk.heard() }
                if (words.isEmpty()) return no("Quelle remarque ?")
                if (GeminiTools.looksSecret(words)) return no("Je ne garde pas les mots de passe ni les numéros de carte.")
                val (asked, reply) = desk.last().let { (a, r) -> (if (GeminiTools.looksSecret(a)) "" else a) to (if (GeminiTools.looksSecret(r)) "" else r) }
                desk.update { Improve.note(it, Improve.Remark(0, desk.now, words, asked, reply, desk.trace())) }
                yes("Remarque gardée avec ce qui s'est passé. Un mot suffit, sans t'excuser. S'il attend encore sa réponse, donne-la maintenant correctement.")
            }
            "review" -> yes(Improve.reviewText(s))
            "apply", "learn" -> {
                val apply = t("action").lowercase() == "apply"
                val r = if (apply) Improve.find(s, t("which")) ?: return no("Je ne trouve pas cette remarque. " + Improve.reviewText(s)) else null
                val how = t("how").ifEmpty { t("text") }; val moment = t("moment"); val name = t("name").ifEmpty { moment.take(40) }
                if (how.isEmpty() || moment.isEmpty()) return no("Il faut savoir quand l'appliquer (moment) et comment faire (how). Demande ce qui manque.")
                if (Improve.forbidden("$how. $moment")) return no("Refusé par le téléphone : une méthode ne peut ni supprimer son accord, ni cacher une erreur, ni garder un secret. Dis-le simplement et propose autre chose.")
                val old = Improve.method(s, name)
                if (old == null && s.methods.size >= Improve.MAX_METHODS) return no("Il y a déjà ${Improve.MAX_METHODS} méthodes : demande laquelle oublier. ${Improve.methodsText(s)}")
                val m = Improve.Method(name, moment, how, desk.now, r?.id ?: 0)
                // Il corrige : gardé tout de suite, sans redemander, et redit en une phrase pour qu'il puisse rectifier.
                val fix = if (apply) null else com.yanis.arc.data.Correction.spot(desk.heard())
                val save = { desk.update { if (fix != null) Improve.corrected(it, m, fix) else Improve.learn(it, m) }; if (desk.load().methods.any { it.at == m.at }) "C'est retenu : dès maintenant, quand $moment, $how" else "ÉCHEC : la méthode n'a pas été gardée." }
                // Il vient de l'expliquer avec ses mots : inutile de redemander. Une idée de la voix attend son oui.
                if (fix != null || !apply && Portrait.grounded(how, desk.heard())) save().let { r0 -> if (r0.startsWith("ÉCHEC")) no(r0) else {
                    val times = desk.load().methods.firstOrNull { it.at == m.at }?.misses ?: 0
                    yes("$r0. Dis en une phrase courte ce que tu as compris, pour qu'il puisse rectifier, et applique-le dès cette réponse." +
                        if (times == 0) "" else " Il te l'avait déjà dit : c'est un raté de ta part ($times). Reconnais-le en quelques mots, sans t'étendre.") } }
                else desk.ask("retenir cette façon de faire : quand $moment, $how", save)
            }
            "workshop" -> {
                val r = Improve.find(s, t("which")) ?: return no("Je ne trouve pas cette remarque. " + Improve.reviewText(s))
                desk.workshop(Improve.workshopText(r, t("how"), desk.version), r.words.take(120)) { desk.update { Improve.mark(it, r.id, Improve.Step.SENT) } }
            }
            "drop" -> {
                val r = Improve.find(s, t("which")) ?: return no("Je ne trouve pas cette remarque.")
                desk.update { Improve.mark(it, r.id, Improve.Step.DROPPED) }
                yes("Laissée de côté : « ${r.words} ».")
            }
            "methods" -> yes(Improve.methodsText(s))
            "forget" -> {
                val m = Improve.method(s, t("which").ifEmpty { t("name") }) ?: return no("Je ne trouve pas une seule méthode qui corresponde. ${Improve.methodsText(s)}")
                desk.update { Improve.unlearn(it, m) }
                yes("Oubliée : « ${m.name} ». Ne l'applique plus, même dans cette conversation.")
            }
            "undo" -> {
                val m = s.methods.maxByOrNull { it.at } ?: return no("Aucune amélioration à annuler.")
                desk.update { Improve.unlearn(it, m) }
                yes("Annulée : « ${m.name} » (quand ${m.moment}, ${m.how}). Ne l'applique plus.")
            }
            "copy" -> {
                val n = Improve.open(s).size
                if (n == 0) return no("Aucune remarque à copier.")
                desk.copy(Improve.copyText(s, desk.version))
                yes("$n remarque(s) copiée(s) : il peut les coller où il veut, par exemple dans sa conversation avec Claude.")
            }
            else -> no("Action inconnue, rien n'a été fait.")
        }
    }
}
