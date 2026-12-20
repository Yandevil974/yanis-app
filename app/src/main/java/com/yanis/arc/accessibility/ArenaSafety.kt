package com.yanis.arc.accessibility

import java.net.URI
import java.util.Locale

/** Vérification restrictive : seulement la page officielle, jamais un sous-domaine arbitraire. */
object ArenaSafety {
    fun isArenaAddress(raw: String): Boolean = try {
        // Samsung Internet peut encadrer le domaine avec des marques de direction
        // invisibles. On n'en retire qu'aux extrémités, jamais au milieu du nom.
        val text = raw.trim { it.isWhitespace() || it == '\u200e' || it == '\u200f' }
        if (text.any { it.isWhitespace() } || text.isEmpty()) false else {
            val url = if (text.contains("://")) text else "https://$text"
            val uri = URI(url)
            val host = uri.host?.lowercase(Locale.ROOT)
            uri.scheme?.lowercase(Locale.ROOT) == "https" && uri.userInfo == null &&
                (uri.port == -1 || uri.port == 443) && host in setOf("arena.ai", "www.arena.ai")
        }
    } catch (_: Exception) { false }

    /** Sites de discussion sans lien de recherche direct : seuls ceux-ci peuvent recevoir un texte automatiquement. */
    @Volatile var fillHosts: Set<String> = setOf("arena.ai", "www.arena.ai", "gemini.google.com", "grok.com", "www.grok.com")

    /** Même rigueur que isArenaAddress (https, sans identifiant, hôte exact), pour la liste ci-dessus. */
    fun isAllowedAddress(raw: String): Boolean = try {
        val text = raw.trim { it.isWhitespace() || it == '\u200e' || it == '\u200f' }
        if (text.any { it.isWhitespace() } || text.isEmpty()) false else {
            val uri = URI(if (text.contains("://")) text else "https://$text")
            uri.scheme?.lowercase(Locale.ROOT) == "https" && uri.userInfo == null &&
                (uri.port == -1 || uri.port == 443) && uri.host?.lowercase(Locale.ROOT) in fillHosts
        }
    } catch (_: Exception) { false }

    private val placeholders = setOf(
        "ask anything...", "ask anything…", "ask gemini", "demandez à gemini", "demander à gemini",
        "ask grok anything", "what do you want to know?", "que voulez-vous savoir ?",
        "how can claude help you today?", "reply to claude…", "reply to claude...", "message chatgpt", "ask chatgpt", "describe your song", "ask anything", "ask a follow-up"
    )

    fun replaceablePlaceholder(text: CharSequence?): Boolean {
        val t = text?.toString()?.trim()?.lowercase(Locale.ROOT) ?: return false
        return t in placeholders
    }

    /** Autorisé uniquement pour le champ choisi par l'utilisateur après divulgation explicite. */
    fun replaceableArenaPlaceholder(text: CharSequence?): Boolean {
        val trimmed = text?.toString()?.trim() ?: return false
        return trimmed.equals("Ask anything...", ignoreCase = true) ||
            trimmed.equals("Ask anything…", ignoreCase = true)
    }

    /** Une demande explicite autorise aussi un brouillon identique, jamais un autre texte. */
    fun mayReuseMatchingDraft(visited: Int, matchingCount: Int, query: String, fieldText: String): Boolean =
        visited <= 500 && matchingCount == 1 && query.isNotBlank() && fieldText == query

    /** Ne choisir automatiquement qu'un indice unique, après analyse complète. */
    fun maySelectUniquePlaceholder(visited: Int, recognizedCount: Int, placeholderCount: Int): Boolean =
        visited <= 500 && recognizedCount == 0 && placeholderCount == 1

    /** Brouillon remplaçable uniquement si l'invite est identifiée et sans autre champ éditable. */
    fun mayReplaceIdentifiedDraft(visited: Int, editableCount: Int, promptCount: Int): Boolean =
        visited <= 500 && editableCount == 1 && promptCount == 1

    /** Une action acceptée ne suffit pas : relire le texte exact avant l'envoi. */
    fun isVerifiedFill(visible: Boolean, password: Boolean, actual: String?, query: String): Boolean =
        visible && !password && query.isNotBlank() && actual == query

    fun isSendLabel(label: String): Boolean = label.trim().lowercase(Locale.ROOT) in
        setOf("send", "send message", "send prompt", "submit", "submit message", "envoyer", "envoyer le message", "envoyer la demande")

    /** Le bouton doit être à proximité immédiate du champ, pas ailleurs dans la page. */
    fun nearComposer(field: List<Int>, button: List<Int>): Boolean {
        if (field.size != 4 || button.size != 4) return false
        val (fl, ft, fr, fb) = field; val (bl, bt, br, bb) = button
        val fw = fr.toLong() - fl; val fh = fb.toLong() - ft
        val bw = br.toLong() - bl; val bh = bb.toLong() - bt
        if (fw <= 0 || fh <= 0 || bw <= 0 || bh <= 0) return false
        val centerX = (bl.toLong() + br) / 2; val centerY = (bt.toLong() + bb) / 2
        return centerX >= fl && centerX <= fr + fh && centerY >= ft - fh && centerY <= fb + fh && bw <= fw && bh <= fh * 2
    }

    /** Une enveloppe du champ doit rester petite et contenir complètement le champ. */
    fun tightContainer(outer: List<Int>, inner: List<Int>): Boolean {
        if (outer.size != 4 || inner.size != 4) return false
        val (ol, ot, oright, ob) = outer
        val (il, it, ir, ib) = inner
        val ow = oright.toLong() - ol; val oh = ob.toLong() - ot
        val iw = ir.toLong() - il; val ih = ib.toLong() - it
        return ow > 0 && oh > 0 && iw > 0 && ih > 0 &&
            ol <= il && ot <= it && oright >= ir && ob >= ib &&
            ow <= iw * 2 && oh <= ih * 2 && ow * oh <= iw * ih * 2
    }

    /** Les critères de choix du champ sont indépendants de son contenu. */
    fun mayUseSelectedField(sameNode: Boolean, sameWindow: Boolean, focused: Boolean,
                            visible: Boolean, password: Boolean, empty: Boolean,
                            supportsText: Boolean, isAddressBar: Boolean): Boolean =
        selectedFieldBlock(sameNode, sameWindow, focused, visible, password, empty, supportsText, isAddressBar) == '0'

    /** Un seul code technique par refus ; ne contient aucun texte provenant de l'écran. */
    fun selectedFieldBlock(sameNode: Boolean, sameWindow: Boolean, focused: Boolean,
                           visible: Boolean, password: Boolean, empty: Boolean,
                           supportsText: Boolean, isAddressBar: Boolean): Char = when {
        !sameNode -> 'N'
        !sameWindow -> 'W'
        !focused -> 'F'
        !visible -> 'V'
        password -> 'P'
        !empty -> 'B'
        !supportsText -> 'T'
        isAddressBar -> 'A'
        else -> '0'
    }

    fun isPromptHint(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
        return listOf("message", "prompt", "ask anything", "ask gemini", "demandez à gemini", "ask grok", "what do you want to know", "ask a question", "question", "pose ta question", "posez votre question", "écris", "ecris").any { it in normalized }
    }
}
