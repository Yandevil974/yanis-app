package com.yanis.arc.voice.gemini

/**
 * Écouter vraiment : si Yanis demande une action et que la réponse ne contient aucun acte, ou s'il doit répéter,
 * le téléphone redonne à Gemini les mots exacts. Une seule reprise par phrase. Pur : testable.
 */
object Heed {
    private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^a-z0-9?]+"), " ").trim()

    /** Il se plaint de ne pas être écouté, ou répète. */
    fun complains(said: String): Boolean = Regex("(ce n est|c est|c etait) pas (du tout )?(ca|cela|ce que)|tu (ne )?m ecoute|ecoute (moi|ce que)|je (te |t )?(l )?ai (deja |pourtant )?(demande|dit)\\b|c est pas ma (demande|question)|je (me )?repete|tu (n )?as (pas|rien) compris|tu (ne )?comprends (pas|rien)|reponds a ma|fais ce que je|a cote de la plaque")
        .containsMatchIn(norm(said))

    /** Il confie quelque chose à Claude, ou veut une création : ce n'est jamais une définition qu'il attend. */
    fun delegates(said: String): Boolean {
        val s = norm(said)
        if (defines(s)) return false
        return Regex("(demande|dis|confie|donne|transmets|vois|fais) .{0,30}\\bclaude\\b|\\bclaude\\b (doit|peut|pourrait|fasse|fait|me fasse|cree|prepare)|(avec|par) claude\\b").containsMatchIn(s) ||
            Regex("\\b(fais|fait|faire|cree|creer|prepare|preparer|genere|veux|voudrais|faut|mets)\\b.{0,40}\\b(artefact|artefacts|artifact|artifacts|page|fiche|tableau)\\b").containsMatchIn(s)
    }
    private val MAKE = Regex("\\b(re)?(fai[st]|faire|fasses?|cree[rs]?|construi\\w*|prepar\\w*|gener\\w*|etabli\\w*|modifi\\w*|adapt\\w*|ajust\\w*|corrig\\w*|chang\\w*|integr\\w*|mets|mettre|veux|voudrais|souhaite|nouveau|reconstrui\\w*)\\b")
    private val SPORT = Regex("\\b(muscu\\w*|sport|sportif|fitness|entrain\\w*|seances?|repas|aliment\\w*|nutrition|muscles?|coach|objectif|1 ?rm|jambes|biceps|abdos|seche|mon (nouveau )?programme|nouveau programme)\\b")
    private val OTHER = Regex("\\b(handisport|jeunes|tele|television|voyage|vacances|visite|cours|travail|boulot|week end|soiree|informatique|appareil|machine a laver)\\b")
    /** Il a dit lui-même « page » ou « artefact » : alors seulement, une page convient. */
    fun saysPage(said: String): Boolean = Regex("\\b(page|pages|artefacts?|artifacts?|fiche|tableau|pdf)\\b").containsMatchIn(norm(said))
    /** Il veut un programme de sport fait ou changé : c'est écrit dans Fitness, jamais dans une page ni à l'atelier. */
    fun wantsProgram(said: String): Boolean = norm(said).let { "programme" in it.split(" ") && MAKE.containsMatchIn(it) && SPORT.containsMatchIn(it) && !OTHER.containsMatchIn(it) && !defines(it) }
    /** « Montre mon programme » : celui de Fitness. */
    fun showsProgram(said: String): Boolean = norm(said).let { Regex("\\b(mon|le|nouveau) (nouveau )?programme\\b").containsMatchIn(it) && !OTHER.containsMatchIn(it) && !saysPage(said) }
    private fun defines(s: String) = Regex("c est quoi|qu est ce qu|ca veut dire|signifie|definition|definis|explique (moi )?(ce que|c est)").containsMatchIn(s)

    /** « C'est fait » annoncé. Une question ou une condition n'est pas une affirmation. */
    fun claims(reply: String): Boolean = reply.split(Regex("(?<=[.!?])\\s+")).any { x ->
        val s = norm(x)
        !x.trimEnd().endsWith("?") && !Regex("\\b(si|des que|quand|pas|rien|aurais|pourrais|vais|peux|pouvez|veux|voulez)\\b").containsMatchIn(s) &&
            Regex("\\bc est (bien |deja )?(fait|note|prepare|enregistre|efface|supprime|ajoute|cree|en place|programme|modifie|remplace)\\b|\\bj ai (bien |deja )?(note|prepare|enregistre|efface|supprime|ajoute|cree|programme|modifie|remplace|place|inscrit)\\b").containsMatchIn(s)
    }
    /** Une demande d'agir, au début de la phrase ou après « tu peux ». */
    fun wantsAct(said: String): Boolean = Regex("^(alors |bon |ok |yanis |non |stp |maintenant |et )*(tu peux |peux tu |tu pourrais |je veux que tu |je voudrais que tu |il faut que tu )?(me |m |le |la |les |l )?(fais|fasses|faire|prepare|prepares|cree|crees|efface|effaces|effacer|supprime|enleve|ajoute|remplace|note|lance|deplace|change|modifie|enregistre|mets|programme|annule|decale)\\b")
        .containsMatchIn(norm(said)) && !defines(norm(said))

    /** Rien n'a été fait dans ce tour alors qu'il le fallait : texte à redonner à Gemini, sinon null. */
    fun nudge(said: String, reply: String, acted: Boolean, before: List<String> = emptyList(), justDone: Boolean = false): String? {
        if (acted || said.isBlank() || reply.isBlank()) return null
        val asks = reply.trimEnd().endsWith("?")
        val words = said.replace(Regex("[\\[\\]«»]+"), " ").trim().take(700)
        val earlier = before.takeLast(3).joinToString(" / ") { it.replace(Regex("[\\[\\]«»]+"), " ").trim().take(300) }
        return when {
            complains(said) && !asks -> "[SYSTÈME] Vérification du téléphone : Yanis dit que tu n'as pas répondu à sa demande, et aucun outil n'a été utilisé. Ses phrases, de la plus ancienne à la dernière : « $earlier / $words ». " +
                "Dis en une phrase ce qu'il veut vraiment, sans excuse ni explication, puis fais-le tout de suite avec l'outil qui convient. Si deux sens sont possibles, pose une seule question courte."
            delegates(said) && !asks -> "[SYSTÈME] Vérification du téléphone : Yanis a demandé de confier ou de créer quelque chose et rien n'est parti. Ses mots : « $words ». Ne définis rien et n'explique rien : appelle maintenant ask_claude (create pour une page, une fiche ou un artefact ; ask pour une question) ou sport_coach si c'est pour l'appli Fitness, avec sa demande entière."
            !justDone && wantsAct(said) && claims(reply) -> "[SYSTÈME] Vérification du téléphone : tu viens d'annoncer que c'est fait, mais aucun outil n'a été utilisé, donc rien n'est fait. Ses mots : « $words ». Dis simplement que ce n'était pas encore fait et fais-le maintenant avec l'outil qui convient, ou dis franchement que tu ne peux pas et pourquoi."
            else -> null
        }
    }

    /** Il parle de la réponse précédente de Claude, ou veut une création à partir d'elle. */
    fun refersBack(said: String): Boolean = Regex("(ce que|comme|suite a|d apres|selon|avec|a partir de|reprends?|sa|cette|la|ses) .{0,24}(claude|reponse|conseil|conseille|conseils|preconis\\w*|propos\\w*|recommand\\w*|analyse|bilan)|\\b(il|claude) (a|m a|t a) (dit|repondu|conseille|preconise|propose|recommande)|precedent|tout a l heure").containsMatchIn(norm(said))

    /** La demande complète pour Claude : ses mots exacts d'abord, puis ce qui précède s'il s'y réfère. */
    fun forClaude(question: String, said: List<String>, lastAnswer: String): String {
        val exact = said.takeLast(3).joinToString(" / ") { it.trim() }.take(1_500)
        val back = lastAnswer.isNotBlank() && (refersBack(question) || refersBack(exact))
        return question + (if (exact.isBlank()) "" else "\n\nMots exacts de Yanis (ils priment sur la demande ci-dessus en cas de différence) : « $exact »") +
            (if (!back) "" else "\n\nTa réponse précédente, à laquelle il se réfère :\n${lastAnswer.take(5_000)}")
    }

    const val RULES = "ÉCOUTE, règle la plus importante, avant toutes les autres : réponds exactement à ce qu'il vient de demander, pas à un mot de sa phrase. À une question, la première phrase contient la réponse ; à un ordre, l'action ; rien d'autre ne s'y ajoute. " +
        "« Fais, prépare, crée, mets, efface, change, note, demande » veulent dire agir : utilise l'outil tout de suite, sans définir les mots, sans expliquer comment tu fonctionnes ni lister tes outils. N'explique un mot que s'il demande « c'est quoi ». " +
        "Avant de répondre sur ses applis, son agenda ou son programme, va lire avec l'outil au lieu de deviner. Ne dis jamais « je ne peux pas » sans avoir essayé l'outil le plus proche ; si c'est vraiment impossible, dis pourquoi en une phrase et propose la solution la plus proche. " +
        "Si sa phrase a deux sens possibles ou si tu as mal entendu, pose une seule question courte au lieu d'inventer. S'il se corrige ou répète, c'est que tu t'es trompé : reprends sa demande en une phrase et fais-la, sans te justifier. " +
        "Une demande en plusieurs parties se traite en entier : vérifie à la fin que tu n'as rien oublié. « Suite à ce que Claude a dit », « avec ses conseils » : transmets à Claude sa demande complète, le téléphone y joint la réponse précédente. " +
        "« Artefact », « page », « fiche », « tableau à regarder » = ask_claude create, seulement s'il dit un de ces mots. " +
        "« Fais, change ou intègre mon programme », avec ou sans les repas = sport_coach program : il est écrit dans l'appli Fitness, jamais dans une page, et jamais par l'atelier. Aucune nouvelle APK n'est nécessaire pour cela : ne le dis jamais. « Mon programme » tout court = sport_coach read avec what programme, et sport_do open programme pour le montrer. "
}
