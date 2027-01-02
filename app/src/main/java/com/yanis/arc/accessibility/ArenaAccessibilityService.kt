package com.yanis.arc.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/** Envoi Arena uniquement après une demande explicite, avec contrôles et au plus un clic. */
class ArenaAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile private var active: ArenaAccessibilityService? = null
        fun isConnected(): Boolean = active != null
        fun arm(query: String): Boolean {
            val service = active ?: return false
            service.clearPending()
            service.pending = query
            service.diagnostic = 0
            service.trace = ArenaFieldTrace()
            service.deadline = SystemClock.elapsedRealtime() + 30_000L
            service.handler.removeCallbacks(service.attempt)
            service.handler.postDelayed(service.attempt, 500)
            return true
        }
        fun cancel() { active?.clearPending() }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var pending: String? = null
    private var deadline = 0L
    private var filledField: AccessibilityNodeInfo? = null
    private var filledWindow = -1
    private var filledPackage: String? = null
    private var verifyUntil = 0L
    private var awaitingVerification = false
    // Nœud indiqué par un geste de l'utilisateur, en mémoire seulement.
    private var clickedField: AccessibilityNodeInfo? = null
    // Étape atteinte seulement, sans conserver ni afficher le contenu des pages.
    private var diagnostic = 0
    // Indicateurs techniques éphémères : aucun texte, URL ou identifiant de page.
    private var trace = ArenaFieldTrace()
    private val addressIds = mapOf(
        "com.android.chrome" to setOf("com.android.chrome:id/url_bar"),
        "com.sec.android.app.sbrowser" to setOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"),
        "com.brave.browser" to setOf("com.brave.browser:id/url_bar")
    )

    private val attempt = object : Runnable {
        override fun run() {
            val query = pending ?: return
            if (awaitingVerification && SystemClock.elapsedRealtime() >= verifyUntil) {
                clearPending()
                Toast.makeText(this@ArenaAccessibilityService, "YANIS : texte non confirmé après attente. Aucun envoi ; vérifiez le champ.", Toast.LENGTH_LONG).show()
                return
            }
            if (SystemClock.elapsedRealtime() >= deadline) {
                val reason = when (diagnostic) {
                    0 -> "navigateur compatible non détecté"
                    1 -> "barre d'adresse inaccessible"
                    2 -> "adresse du navigateur illisible ou en cours de saisie"
                    3 -> "adresse Arena non reconnue"
                    4 -> "champ Arena non identifié : touchez le champ puis réessayez"
                    else -> "bouton d'envoi non identifié : vérifiez et envoyez vous-même"
                }
                val message = when (diagnostic) {
                    4 -> "YANIS champ : ${trace.fieldDetails()} C${if (trace.click) 1 else 0} F${if (trace.focusSupportsText) 1 else 0}. Aucun envoi."
                    5 -> "YANIS envoi : ${trace.sendDetails()}. Aucun clic."
                    else -> "YANIS : $reason. Aucun envoi."
                }
                clearPending()
                Toast.makeText(this@ArenaAccessibilityService, message, Toast.LENGTH_LONG).show()
                return
            }
            val root = rootInActiveWindow
            if (root != null && (when {
                filledField == null -> tryFill(root, query)
                awaitingVerification -> tryVerifyFill(root, query)
                else -> trySend(root, query)
            })) return
            handler.postDelayed(this, 500)
        }
    }

    override fun onServiceConnected() { super.onServiceConnected(); active = this; runCatching { FillSites.apply(applicationContext) } }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (pending == null || event?.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) return
        if (event.packageName?.toString() !in addressIds.keys) return
        if (filledField != null) {
            clearPending()
            Toast.makeText(this, "YANIS : envoi automatique annulé après votre interaction. Vérifiez la page.", Toast.LENGTH_LONG).show()
            return
        }
        trace.click = true
        val source = event.source
        // Conserver temporairement le nœud du clic, y compris une éventuelle enveloppe
        // non éditable ; aucun texte de l'événement n'est enregistré.
        clickedField = if (source != null && source.isVisibleToUser && !source.isPassword &&
            source.viewIdResourceName !in addressIds.values.flatten()) source else null
        if (clickedField != null && supportsTextEntry(clickedField!!)) trace.editableClick = true
    }
    override fun onInterrupt() { clearPending() }
    override fun onDestroy() { clearPending(); if (active === this) active = null; super.onDestroy() }

    private fun clearPending() {
        pending = null; clickedField = null; filledField = null; filledWindow = -1
        filledPackage = null; awaitingVerification = false; verifyUntil = 0L
        handler.removeCallbacks(attempt)
    }

    private fun supportsTextEntry(node: AccessibilityNodeInfo): Boolean = node.isEditable ||
        node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }

    /** Un clic sur une enveloppe proche est acceptable seulement si c'est un ancêtre direct
     * du champ focalisé, de taille comparable. Un clic sur toute la page ne suffit jamais. */
    private fun isClickedFieldOrTightParent(clicked: AccessibilityNodeInfo, field: AccessibilityNodeInfo): Boolean {
        if (clicked.windowId != field.windowId) return false
        if (clicked == field) return true
        if (field.parent != clicked) return false
        val outer = android.graphics.Rect(); val inner = android.graphics.Rect()
        clicked.getBoundsInScreen(outer); field.getBoundsInScreen(inner)
        return ArenaSafety.tightContainer(
            listOf(outer.left, outer.top, outer.right, outer.bottom),
            listOf(inner.left, inner.top, inner.right, inner.bottom)
        )
    }

    /** true signifie que l'essai est terminé, pas nécessairement réussi. */
    private fun tryFill(root: AccessibilityNodeInfo, query: String): Boolean {
        val pkg = root.packageName?.toString() ?: return false
        val ids = addressIds[pkg] ?: return false
        diagnostic = maxOf(diagnostic, 1)
        val bars = ids.flatMap { root.findAccessibilityNodeInfosByViewId(it) }
            .filter { it.isVisibleToUser }
        if (bars.size != 1) return false
        diagnostic = maxOf(diagnostic, 2)
        // Une barre en cours d'édition ne prouve pas quelle page est réellement ouverte.
        val bar = bars.single()
        if (bar.isFocused || bar.text.isNullOrBlank()) return false
        diagnostic = maxOf(diagnostic, 3)
        if (!ArenaSafety.isAllowedAddress(bar.text.toString())) return false
        diagnostic = maxOf(diagnostic, 4)

        val fields = mutableListOf<AccessibilityNodeInfo>()
        val placeholders = mutableListOf<AccessibilityNodeInfo>()
        val matchingDrafts = mutableListOf<AccessibilityNodeInfo>()
        val editableFields = mutableListOf<AccessibilityNodeInfo>()
        val promptFields = mutableListOf<AccessibilityNodeInfo>()
        var visited = 0
        var editCount = 0
        var actionCount = 0
        var filledCount = 0
        var hintCount = 0
        fun scan(node: AccessibilityNodeInfo) {
            if (++visited > 500) return
            // Certains navigateurs exposent le texte indicatif comme texte du champ,
            // mais on ne l'utilise ainsi que si Android l'identifie comme indice.
            val hint = listOfNotNull(node.hintText?.toString(), node.contentDescription?.toString(),
                if (node.isShowingHintText) node.text?.toString() else null).joinToString(" ")
            if (node.isVisibleToUser && !node.isPassword && node.viewIdResourceName !in ids) {
                if (node.isEditable) editCount++
                if (node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }) actionCount++
                if (supportsTextEntry(node) && !node.text.isNullOrBlank() && !node.isShowingHintText) filledCount++
                if (ArenaSafety.isPromptHint(hint)) hintCount++
            }
            if (node.isVisibleToUser && !node.isPassword && supportsTextEntry(node) && node.viewIdResourceName !in ids) {
                editableFields.add(node)
                if (ArenaSafety.isPromptHint(hint)) promptFields.add(node)
            }
            val empty = node.text.isNullOrBlank() || node.isShowingHintText
            if (node.isVisibleToUser && node.isEditable && !node.isPassword && empty &&
                node.viewIdResourceName !in ids && ArenaSafety.isPromptHint(hint)) fields.add(node)
            // Indication exposée comme texte par Chrome, même sans indicateur Android.
            // Un champ unique et le consentement explicite restent indispensables.
            if (node.isVisibleToUser && !node.isPassword && supportsTextEntry(node) &&
                node.viewIdResourceName !in ids && ArenaSafety.replaceablePlaceholder(node.text)) placeholders.add(node)
            if (node.isVisibleToUser && !node.isPassword && supportsTextEntry(node) &&
                node.viewIdResourceName !in ids && node.text?.toString() == query) matchingDrafts.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { scan(it) }
        }
        scan(root)
        trace.editableCount = editCount
        trace.actionCount = actionCount
        trace.filledCount = filledCount
        trace.promptCount = hintCount
        trace.editablePromptCount = promptFields.size
        trace.scanLimit = visited > 500
        // Un texte déjà présent n'est pas la preuve qu'il a été créé par YANIS.
        // La demande explicite autorise son envoi seulement s'il correspond exactement.
        if (ArenaSafety.mayReuseMatchingDraft(visited, matchingDrafts.size, query, matchingDrafts.firstOrNull()?.text?.toString().orEmpty())) {
            val matching = matchingDrafts.single()
            if (!matching.refresh() || !matching.isVisibleToUser || matching.isPassword || matching.text?.toString() != query) return false
            val current = rootInActiveWindow ?: return false
            if (current.windowId != root.windowId || current.packageName?.toString() != pkg) return false
            val currentBars = ids.flatMap { current.findAccessibilityNodeInfosByViewId(it) }.filter { it.isVisibleToUser }
            if (currentBars.size != 1 || currentBars.single().isFocused ||
                currentBars.single().text?.toString()?.let { ArenaSafety.isAllowedAddress(it) } != true) return false
            filledField = matching
            filledWindow = root.windowId
            filledPackage = pkg
            diagnostic = 5
            handler.postDelayed(attempt, 500)
            return true
        }
        // Soit le seul champ reconnu automatiquement, soit le champ réellement touché
        // par l'utilisateur après confirmation et encore focalisé dans cette fenêtre.
        val recognized = if (visited <= 500 && fields.size == 1) fields.single() else null
        // Un brouillon différent ne peut être remplacé automatiquement que si le
        // champ est identifié comme invite et est le seul champ éditable visible.
        val identifiedDraft = if (ArenaSafety.mayReplaceIdentifiedDraft(visited, editableFields.size, promptFields.size)) promptFields.single() else null
        val placeholder = if (ArenaSafety.maySelectUniquePlaceholder(visited, fields.size, placeholders.size)) placeholders.single() else null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val selected = clickedField
        if (visited > 500) trace.scanLimit = true
        if (recognized != null) trace.recognizedHint = true
        if (focused != null) {
            trace.inputFocus = true
            if (supportsTextEntry(focused)) trace.focusSupportsText = true
            if (selected != null && isClickedFieldOrTightParent(selected, focused)) trace.focusMatchesClick = true
        }
        val explicitlySelected = if (focused != null && selected != null) {
            val sameNode = isClickedFieldOrTightParent(selected, focused)
            val block = ArenaSafety.selectedFieldBlock(
                sameNode = sameNode, sameWindow = focused.windowId == root.windowId,
                focused = focused.isFocused, visible = focused.isVisibleToUser, password = focused.isPassword,
                // L'utilisateur a autorisé le remplacement du brouillon Arena.
                empty = true,
                supportsText = supportsTextEntry(focused), isAddressBar = focused.viewIdResourceName in ids
            )
            if (sameNode) {
                trace.block = block
                // Uniquement une comparaison booléenne à l'indice connu ; aucun texte n'est conservé.
                if (focused.text?.toString()?.trim()?.equals("Ask anything...", ignoreCase = true) == true ||
                    focused.text?.toString()?.trim()?.equals("Ask anything…", ignoreCase = true) == true)
                    trace.exactPlaceholder = true
            }
            if (block == '0') focused else null
        } else null
        val field = recognized ?: explicitlySelected ?: placeholder ?: identifiedDraft ?: return false
        val previousText = field.text?.toString()
        // Revérifier que le contenu n'a pas changé depuis la sélection du champ.
        // Un brouillon peut être remplacé uniquement dans le champ identifié ou touché.
        if (!field.refresh()) { trace.block = 'R'; return false }
        val safeContent = field.text?.toString() == previousText && (
            field.text.isNullOrBlank() || field.isShowingHintText ||
            (recognized == null && ArenaSafety.replaceablePlaceholder(field.text)) ||
            field == explicitlySelected || field == identifiedDraft)
        if (field.isPassword || !field.isVisibleToUser || !safeContent) { trace.block = 'C'; return false }
        if (field == explicitlySelected && (!field.isFocused || clickedField?.let { isClickedFieldOrTightParent(it, field) } != true)) {
            trace.block = 'C'; return false
        }
        // Avant l'écriture, reprendre la fenêtre active et sa barre d'adresse :
        // ne jamais utiliser une ancienne preuve après un changement de page.
        val currentRoot = rootInActiveWindow ?: return false
        if (currentRoot.windowId != root.windowId || currentRoot.packageName?.toString() != pkg) return false
        val currentBars = ids.flatMap { currentRoot.findAccessibilityNodeInfosByViewId(it) }.filter { it.isVisibleToUser }
        if (currentBars.size != 1 || currentBars.single().isFocused ||
            currentBars.single().text?.toString()?.let { ArenaSafety.isAllowedAddress(it) } != true) return false
        if (!field.refresh() || field.text?.toString() != previousText || !field.isVisibleToUser ||
            field.isPassword || !supportsTextEntry(field)) return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
        val applied = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!applied) {
            clearPending()
            Toast.makeText(this, "YANIS : saisie non confirmée par le navigateur. Aucun envoi ; vérifiez le champ.", Toast.LENGTH_LONG).show()
            return true
        }
        // Le navigateur peut mettre à jour son arbre après l'action. Ne jamais réécrire
        // durant l'attente, et ne passer à l'envoi qu'après une lecture exacte.
        filledField = field
        filledWindow = root.windowId
        filledPackage = pkg
        awaitingVerification = true
        verifyUntil = minOf(deadline, SystemClock.elapsedRealtime() + 5_000L)
        handler.postDelayed(attempt, 500)
        return true
    }

    private fun tryVerifyFill(root: AccessibilityNodeInfo, query: String): Boolean {
        val field = filledField ?: return false
        val pkg = root.packageName?.toString() ?: return false
        val ids = addressIds[pkg] ?: return false
        if (root.windowId != filledWindow || field.windowId != filledWindow || pkg != filledPackage) {
            clearPending()
            Toast.makeText(this, "YANIS : fenêtre changée. Aucun envoi automatique.", Toast.LENGTH_LONG).show()
            return true
        }
        val bars = ids.flatMap { root.findAccessibilityNodeInfosByViewId(it) }.filter { it.isVisibleToUser }
        if (bars.size != 1 || bars.single().isFocused ||
            bars.single().text?.toString()?.let { ArenaSafety.isAllowedAddress(it) } != true) return false
        if (!field.refresh() || !ArenaSafety.isVerifiedFill(field.isVisibleToUser, field.isPassword, field.text?.toString(), query)) return false
        awaitingVerification = false
        diagnostic = 5
        handler.postDelayed(attempt, 500)
        return true
    }

    /** Ne clique qu'une fois, après contrôle du texte, de la page et d'un bouton identifié. */
    private fun trySend(root: AccessibilityNodeInfo, query: String): Boolean {
        val field = filledField ?: return false
        val pkg = root.packageName?.toString() ?: return false
        val ids = addressIds[pkg] ?: return false
        if (root.windowId != filledWindow || field.windowId != filledWindow || pkg != filledPackage) {
            clearPending()
            Toast.makeText(this, "YANIS : fenêtre changée. Aucun envoi automatique.", Toast.LENGTH_LONG).show()
            return true
        }
        val bars = ids.flatMap { root.findAccessibilityNodeInfosByViewId(it) }.filter { it.isVisibleToUser }
        if (bars.size != 1 || bars.single().isFocused ||
            bars.single().text?.toString()?.let { ArenaSafety.isAllowedAddress(it) } != true) return false
        if (!field.refresh() || !field.isVisibleToUser || field.isPassword || field.text?.toString() != query) {
            clearPending()
            Toast.makeText(this, "YANIS : texte modifié ou inaccessible. Aucun envoi automatique.", Toast.LENGTH_LONG).show()
            return true
        }
        val fieldBounds = android.graphics.Rect().also { field.getBoundsInScreen(it) }
        val buttons = mutableListOf<AccessibilityNodeInfo>()
        var unlabeledNearby = 0
        var visited = 0
        fun scan(node: AccessibilityNodeInfo) {
            if (++visited > 500) return
            val label = node.contentDescription?.toString() ?: node.text?.toString().orEmpty()
            val rect = android.graphics.Rect().also { node.getBoundsInScreen(it) }
            val nearby = ArenaSafety.nearComposer(
                listOf(fieldBounds.left, fieldBounds.top, fieldBounds.right, fieldBounds.bottom),
                listOf(rect.left, rect.top, rect.right, rect.bottom))
            if (node.isVisibleToUser && node.isEnabled && node.isClickable && nearby) {
                if (ArenaSafety.isSendLabel(label)) buttons.add(node)
                if (label.isBlank()) unlabeledNearby++
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { scan(it) }
        }
        scan(root)
        trace.scanLimit = visited > 500
        trace.sendScanCompleted = true
        trace.sendCount = buttons.size
        trace.unlabeledNearbyCount = unlabeledNearby
        if (visited > 500 || buttons.size != 1) return false
        val button = buttons.single()
        if (!button.refresh() || !button.isVisibleToUser || !button.isEnabled || !button.isClickable ||
            !ArenaSafety.isSendLabel(button.contentDescription?.toString() ?: button.text?.toString().orEmpty()) ||
            !field.refresh() || field.text?.toString() != query) return false
        // Revérifier juste avant le clic dans la fenêtre active, sans confiance dans une preuve ancienne.
        val current = rootInActiveWindow ?: return false
        if (current.windowId != filledWindow || current.packageName?.toString() != pkg) return false
        val currentBars = ids.flatMap { current.findAccessibilityNodeInfosByViewId(it) }.filter { it.isVisibleToUser }
        if (currentBars.size != 1 || currentBars.single().isFocused ||
            currentBars.single().text?.toString()?.let { ArenaSafety.isAllowedAddress(it) } != true) return false
        // Une seule tentative ; ACTION_CLICK accepté ne prouve pas la réception serveur.
        clearPending()
        val accepted = button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Toast.makeText(this, if (accepted) "YANIS : bouton d'envoi activé. Vérifiez qu'Arena a reçu la demande."
            else "YANIS : clic refusé. Vérifiez la page avant de réessayer.", Toast.LENGTH_LONG).show()
        return true
    }

}
