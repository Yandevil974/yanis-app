package com.yanis.arc.data

import android.content.Context
import com.yanis.arc.voice.gemini.Heed
import com.yanis.arc.voice.gemini.SpeechStyle
import org.json.JSONObject

/**
 * Sa façon de parler et ce qui lui plaît dans une réponse, mesurées au fil des échanges. Seuls des compteurs sont gardés,
 * jamais ses phrases. Les anciens échanges pèsent de moins en moins : s'il change, Yanis suit. Pur : testable, sauf la fin.
 */
object Manner {
    /** [turns] : ses phrases mesurées ; [words] : leurs mots ; le reste : combien de fois chaque signe est apparu. */
    data class State(val turns: Int = 0, val words: Int = 0, val signs: Map<String, Int> = emptyMap()) {
        fun of(k: String) = signs[k] ?: 0
    }

    private const val CASUAL = "familier"
    private const val LAUGH = "rire"
    private const val WHY = "pourquoi"
    private const val MORE = "detail"
    private const val LESS = "court"
    private const val MIN = 15
    private const val OLD = 400

    private val CASUAL_WORDS = Regex("\\b(ouais|ouaip|ouep|nan|nickel|cool|truc|trucs|boulot|bouffe\\w*|mec|grave|carrement|chelou|kiff\\w*|galere\\w*|balaise|ca roule|c est bon|t as|t es|t inquiete|j sais pas|j suis|vas y|du coup|super|top|taf)\\b")
    private val LAUGHS = Regex("\\b(haha\\w*|ha ha|hihi|mdr|lol|ptdr|je rigole|je plaisante|je deconne|je te (taquine|charrie)|tu m as fait rire|t es drole|tu es drole)\\b")
    private val WHYS = Regex("\\b(pourquoi|pour quelle raison|d ou (ca vient|tu sais)|sur quoi tu te bases)\\b")
    private val MORES = Regex("\\b(detaille\\w*|developpe\\w*|precise|explique\\w* (moi|mieux|davantage)|dis m en plus|en detail|c est a dire)\\b")
    private val LESSES = Regex("\\b(trop long|trop longue|abrege\\w*|fais (plus )?court|plus court|en bref|va (droit )?au but|tu parles trop|va a l essentiel|resume)\\b")
    private val GOOD = Regex("\\b(excellent|genial|parfait|nickel|top|super|bien vu|bonne idee|bien joue|j adore|merci|exactement|carrement|haha\\w*|mdr|tu as raison|t as raison)\\b")
    private val BAD = Regex("\\b(tu m enerves|ca m (enerve|agace|saoule)|lache moi|arrete (de|avec)|tu parles trop|trop long|tu te repetes|tu radotes|t es lourd|tu es lourd|n importe quoi|pas besoin de)\\b")

    /** Le genre de la réponse à laquelle il réagit : longue, ou finie par une question. */
    private fun shape(reply: String): List<String> = listOfNotNull(
        "longue".takeIf { SpeechStyle.norm(reply).split(' ').size > 45 }, "question".takeIf { reply.trimEnd().endsWith("?") })

    /** Un échange : ce qu'il vient de dire, et la réponse d'avant, à laquelle il réagit. */
    fun hear(s: State, said: String, before: String): State {
        val t = SpeechStyle.norm(said); val n = t.split(' ').filter { it.isNotEmpty() }.size
        if (n == 0 || n > 250) return s
        val up = ArrayList<String>()
        if (CASUAL_WORDS.containsMatchIn(t)) up += CASUAL
        if (LAUGHS.containsMatchIn(t)) up += LAUGH
        if (WHYS.containsMatchIn(t)) up += WHY
        if (MORES.containsMatchIn(t)) up += MORE
        if (LESSES.containsMatchIn(t)) up += LESS
        if (before.isNotBlank()) {
            val no = BAD.containsMatchIn(t) || Heed.complains(said)
            if (no || GOOD.containsMatchIn(t)) up += shape(before).map { (if (no) "non:" else "oui:") + it }
        }
        val old = if (s.turns >= OLD) State(s.turns / 2, s.words / 2, s.signs.mapValues { it.value / 2 }.filterValues { it > 0 }) else s
        return State(old.turns + 1, old.words + n, old.signs + up.distinct().associateWith { old.of(it) + 1 })
    }

    /** Ce que cela change dans sa façon de lui parler. Rien tant que trop peu d'échanges le montrent. */
    fun advice(s: State): List<String> {
        if (s.turns < MIN) return emptyList()
        fun share(k: String, percent: Int, least: Int = 3) = s.of(k) >= least && s.of(k) * 100 >= s.turns * percent
        val mean = s.words / s.turns
        val out = ArrayList<String>()
        val wantsLess = s.of(LESS) + s.of("non:longue"); val wantsMore = s.of(MORE) + s.of("oui:longue")
        if (wantsLess >= 2 && wantsLess > wantsMore) out += "il a déjà trouvé tes réponses trop longues : l'essentiel d'abord, la suite seulement s'il la demande"
        else if (wantsMore >= 3 && wantsMore > wantsLess) out += "il aime les détails quand le sujet l'intéresse : va au fond, sans remplissage"
        if (mean <= 7) out += "il parle en phrases courtes et directes : même rythme" else if (mean >= 20) out += "il pense à voix haute, en longues phrases : laisse-le aller au bout, puis réponds à ce qui compte"
        if (share(CASUAL, 20)) out += "il parle familièrement : mots de tous les jours, rien de soutenu, sans cesser de le vouvoyer"
        if (share(LAUGH, 4)) out += "il rit et plaisante volontiers : l'humour et la taquinerie sont les bienvenus"
        if (share(WHY, 8)) out += "il veut savoir pourquoi : donne la raison d'emblée, en quelques mots"
        if (s.of("non:question") >= 2 && s.of("non:question") > s.of("oui:question")) out += "tes questions en fin de réponse l'agacent : propose ou agis, sans relancer"
        return out
    }

    fun note(s: State): String? = advice(s).takeIf { it.isNotEmpty() }?.joinToString(" ; ", "Sa façon de parler et d'écouter, mesurée sur vos échanges, pour accorder la tienne sans l'imiter ni le lui dire : ")

    fun toJson(s: State): String = JSONObject().put("n", s.turns).put("w", s.words).put("s", JSONObject().also { j -> s.signs.forEach { (k, v) -> j.put(k, v) } }).toString()
    fun parse(json: String?): State = runCatching {
        val o = JSONObject(json ?: "{}"); val g = o.optJSONObject("s") ?: JSONObject()
        State(o.optInt("n"), o.optInt("w"), g.keys().asSequence().associateWith { g.optInt(it) })
    }.getOrDefault(State())

    /** « Oublie ma façon de parler ». */
    fun about(topic: String): Boolean = Regex("\\b(facon de parler|maniere de parler|facon de m exprimer|style de parole)\\b").containsMatchIn(SpeechStyle.norm(topic))

    // ---- téléphone
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_maniere", Context.MODE_PRIVATE)
    @Synchronized fun load(ctx: Context): State = parse(prefs(ctx).getString("state", null))
    @Synchronized fun heard(ctx: Context, said: String, before: String) = prefs(ctx).edit().putString("state", toJson(hear(load(ctx), said, before))).apply()
    @Synchronized fun clear(ctx: Context) { prefs(ctx).edit().clear().apply() }
}
