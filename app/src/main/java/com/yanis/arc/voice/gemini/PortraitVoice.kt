package com.yanis.arc.voice.gemini

import android.content.Context
import com.yanis.arc.data.Portrait
import java.time.LocalDate
import org.json.JSONObject

/** Le portrait à la voix : ce que la voix croit est vérifié avec les mots que le téléphone a vraiment entendus. */
class PortraitVoice(private val context: Context, private val heard: () -> String, private val remembered: () -> List<String>) {
    fun run(args: JSONObject): GeminiToolHost.Outcome {
        val text = args.optString("text").trim(); val which = args.optString("which").trim()
        val today = LocalDate.now().toString(); val kind = Portrait.kind(args.optString("kind"))
        fun ok(m: String) = GeminiToolHost.Outcome(true, m)
        fun no(m: String) = GeminiToolHost.Outcome(false, m)
        return when (args.optString("action").trim().lowercase()) {
            "read", "" -> ok(Portrait.read(Portrait.load(context), remembered()) + com.yanis.arc.data.Manner.advice(com.yanis.arc.data.Manner.load(context)).takeIf { it.isNotEmpty() }?.joinToString(" ; ", " Ce que ses échanges montrent de sa façon de parler : ", ".").orEmpty())
            "add" -> when {
                text.isEmpty() -> no("Rien à noter.")
                Portrait.offLimits(text) -> no("Banque et codes ne sont jamais retenus. Dis-le simplement.")
                Portrait.grounded(text, heard()) -> Portrait.update(context) { Portrait.answered(Portrait.add(it, Portrait.Trait(kind, text, today)), System.currentTimeMillis()) to ok("Noté dans le portrait. N'en dis rien, réponds simplement à sa phrase.") }
                else -> guess(kind, text)
            }
            "suppose" -> if (text.isEmpty()) no("Rien à supposer.") else guess(kind, text)
            "confirm" -> Portrait.update(context) { Portrait.confirm(it, which.ifEmpty { text }, today) }
                ?.let { ok("Confirmé par lui, retenu : $it. Un mot suffit.") } ?: no("Cette supposition ne lui a pas encore été posée, ou n'existe plus. Rien n'est retenu.")
            "refuse" -> Portrait.update(context) { Portrait.refuse(it, which.ifEmpty { text }) }
                ?.let { ok("Abandonné, ce ne sera plus proposé : $it.") } ?: no("Aucune supposition de ce genre.")
            "forget" -> if (com.yanis.arc.data.Manner.about(which.ifEmpty { text })) { com.yanis.arc.data.Manner.clear(context); ok("Ce qui était mesuré de sa façon de parler est effacé.") } else Portrait.update(context) { Portrait.forget(it, which.ifEmpty { text }) }.let {
                if (it.isEmpty()) no("Rien dans le portrait à ce sujet. S'il l'avait fait retenir exprès, utilise forget.") else ok("Effacé du portrait : ${it.joinToString(" ; ")}.") }
            "fix" -> if (which.isEmpty() || text.isEmpty() || Portrait.offLimits(text)) no("Il faut le trait à corriger (which) et la bonne version (text), sur un sujet permis.")
                else Portrait.update(context) { s -> val (n, gone) = Portrait.forget(s, which); Portrait.add(n, Portrait.Trait(gone.firstOrNull()?.let { g -> s.traits.firstOrNull { it.text == g }?.kind } ?: kind, text, today)) to gone }
                    .let { ok("Corrigé : $text." + if (it.isEmpty()) " L'ancienne version n'a pas été trouvée, relis le portrait." else " Remplacé : ${it.joinToString(" ; ")}.") }
            "quiet" -> Portrait.update(context) { it.copy(quiet = true) to ok("Plus de questions pour le connaître. Il peut dire « reprends tes questions ».") }
            "curious" -> Portrait.update(context) { it.copy(quiet = false) to ok("Les questions reprennent, deux par jour au plus.") }
            else -> no("Action inconnue.")
        }
    }

    private fun guess(kind: Portrait.Kind, text: String): GeminiToolHost.Outcome {
        if (Portrait.intimate(text)) return GeminiToolHost.Outcome(false, "Un sujet intime ne se devine pas : rien n'est gardé. N'en parle pas.")
        if (Portrait.offLimits(text)) return GeminiToolHost.Outcome(false, "Ce sujet n'entre pas dans le portrait. N'en parle pas.")
        Portrait.update(context) { Portrait.suppose(it, Portrait.Guess("idee-" + text.lowercase().hashCode().toString(36), kind, text, "impression au fil des conversations")) to Unit }
        return GeminiToolHost.Outcome(true, "Gardé comme simple supposition, pas comme un fait : le téléphone te dira quand la lui poser. N'en dis rien, réponds à sa phrase.")
    }
}
