package com.yanis.arc.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.yanis.arc.voice.gemini.GeminiScreenRules
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Contrôle de l'écran sur demande vocale. Aucune action spontanée : le service attend les appels de la voix Gemini.
 * Refuse les applis protégées (GeminiScreenRules), les champs de mot de passe, et ne lit rien en arrière-plan.
 */
class YanisControlService : AccessibilityService() {
    companion object {
        @Volatile private var active: YanisControlService? = null
        fun isConnected(): Boolean = active != null

        data class Item(val label: String, val clickable: Boolean, val editable: Boolean)
        data class Screen(val pkg: String, val items: List<Item>, val blocked: Boolean)
        data class Result(val ok: Boolean, val message: String)

        fun read(): Screen? = active?.onMain { it.readScreen() }
        fun click(label: String): Result = active?.onMain { it.clickLabel(label) } ?: Result(false, "Le contrôle de l'écran n'est pas activé.")
        fun type(text: String): Result = active?.onMain { it.typeInto(text) } ?: Result(false, "Le contrôle de l'écran n'est pas activé.")
        fun nav(action: String): Result = active?.onMain { it.navigate(action) } ?: Result(false, "Le contrôle de l'écran n'est pas activé.")
        fun foregroundPackage(): String? = active?.onMain { it.rootInActiveWindow?.packageName?.toString() }
        /** Capture JPEG réduite, ou null (appli protégée, Android trop ancien, refus). */
        fun screenshot(): ByteArray? = active?.captureJpeg()
    }

    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() { super.onServiceConnected(); active = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { if (active === this) active = null; super.onDestroy() }

    private fun <T> onMain(block: (YanisControlService) -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return block(this)
        val task = FutureTask { block(this) }
        main.post(task)
        return try { task.get(4, TimeUnit.SECONDS) } catch (_: Exception) { null }
    }

    private fun label(n: AccessibilityNodeInfo): String =
        GeminiScreenRules.clean(n.text?.toString()?.takeIf { it.isNotBlank() }
            ?: n.contentDescription?.toString()?.takeIf { it.isNotBlank() }
            ?: n.hintText?.toString().orEmpty())

    private fun readScreen(): Screen? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty()
        if (GeminiScreenRules.isBlockedPackage(pkg)) return Screen(pkg, emptyList(), true)
        val items = ArrayList<Item>()
        var visited = 0
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || visited > 400 || items.size >= 45) return
            visited++
            if (n.isVisibleToUser && !n.isPassword) {
                val l = label(n)
                if (l.isNotEmpty() && (n.isClickable || n.isEditable || n.childCount == 0)) {
                    if (items.none { it.label == l && it.clickable == n.isClickable }) items.add(Item(l, n.isClickable, n.isEditable))
                }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return Screen(pkg, items, false)
    }

    /** (nœud cliquable unique ou null, nombre de correspondances) */
    private fun findClickable(wanted: String): Pair<AccessibilityNodeInfo?, Int> {
        val root = rootInActiveWindow ?: return null to 0
        if (GeminiScreenRules.isBlockedPackage(root.packageName?.toString())) return null to -1
        val w = wanted.trim().lowercase()
        val exact = ArrayList<AccessibilityNodeInfo>()
        val partial = ArrayList<AccessibilityNodeInfo>()
        var visited = 0
        fun clickableOf(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            var c: AccessibilityNodeInfo? = n
            var depth = 0
            while (c != null && depth < 6) { if (c.isClickable && c.isVisibleToUser) return c; c = c.parent; depth++ }
            return null
        }
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || visited > 600) return
            visited++
            if (!n.isPassword) {
                val l = label(n).lowercase()
                if (l.isNotEmpty()) {
                    val target = if (l == w) exact else if (l.contains(w)) partial else null
                    if (target != null) clickableOf(n)?.let { c -> if (target.none { it == c }) target.add(c) }
                }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        val list = if (exact.isNotEmpty()) exact else partial
        return (if (list.size == 1) list[0] else null) to list.size
    }

    private fun clickLabel(wanted: String): Result {
        if (wanted.isBlank()) return Result(false, "Il me faut le nom du bouton.")
        val (node, count) = findClickable(wanted)
        return when {
            count == -1 -> Result(false, "Cette application est protégée : je n'y touche pas.")
            count == 0 -> Result(false, "Je ne vois pas de bouton « $wanted » à l'écran.")
            count > 1 -> Result(false, "$count éléments correspondent à « $wanted » : précise lequel.")
            node!!.performAction(AccessibilityNodeInfo.ACTION_CLICK) -> Result(true, "J'ai appuyé sur « $wanted ».")
            else -> Result(false, "L'appui sur « $wanted » a été refusé par l'application.")
        }
    }

    private fun typeInto(text: String): Result {
        val root = rootInActiveWindow ?: return Result(false, "Aucun écran lisible.")
        if (GeminiScreenRules.isBlockedPackage(root.packageName?.toString())) return Result(false, "Cette application est protégée : je n'y écris pas.")
        var field: AccessibilityNodeInfo? = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (field == null || !field.isEditable) {
            val editable = ArrayList<AccessibilityNodeInfo>()
            fun walk(n: AccessibilityNodeInfo?) {
                if (n == null || editable.size > 3) return
                if (n.isEditable && n.isVisibleToUser) editable.add(n)
                for (i in 0 until n.childCount) walk(n.getChild(i))
            }
            walk(root)
            field = editable.singleOrNull() ?: return Result(false,
                if (editable.isEmpty()) "Je ne vois aucun champ de texte. Touche le champ puis redemande." else "Plusieurs champs : touche celui que tu veux puis redemande.")
        }
        if (field.isPassword) return Result(false, "C'est un champ de mot de passe : je n'y écris jamais.")
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return Result(false, "Le champ a refusé le texte.")
        field.refresh()
        return if (field.text?.toString() == text) Result(true, "Texte écrit dans le champ (vérifié). Rien n'est envoyé.")
        else Result(false, "Je n'ai pas pu confirmer que le texte est bien dans le champ.")
    }

    private fun navigate(action: String): Result = when (action.lowercase()) {
        "back", "retour" -> Result(performGlobalAction(GLOBAL_ACTION_BACK), "Retour.")
        "home", "accueil" -> Result(performGlobalAction(GLOBAL_ACTION_HOME), "Accueil.")
        "recents", "récents" -> Result(performGlobalAction(GLOBAL_ACTION_RECENTS), "Applications récentes.")
        "scroll_down", "scroll_up" -> {
            val root = rootInActiveWindow
            if (root == null || GeminiScreenRules.isBlockedPackage(root.packageName?.toString())) Result(false, "Écran non disponible ou protégé.")
            else {
                var scroller: AccessibilityNodeInfo? = null
                fun walk(n: AccessibilityNodeInfo?) {
                    if (n == null || scroller != null) return
                    if (n.isScrollable) { scroller = n; return }
                    for (i in 0 until n.childCount) walk(n.getChild(i))
                }
                walk(root)
                val a = if (action.lowercase() == "scroll_down") AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                val ok = scroller?.performAction(a) == true
                Result(ok, if (ok) "Défilé." else "Rien à faire défiler ici.")
            }
        }
        else -> Result(false, "Action inconnue.")
    }

    private fun captureJpeg(): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        val pkg = onMain { it.rootInActiveWindow?.packageName?.toString() }
        if (pkg != packageName && GeminiScreenRules.isBlockedPackage(pkg)) return null
        val latch = CountDownLatch(1)
        var out: ByteArray? = null
        main.post {
            try {
                takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        try {
                            val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            val soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            result.hardwareBuffer.close()
                            if (soft != null) {
                                val scale = 1024f / maxOf(soft.width, soft.height)
                                val small = if (scale < 1f) Bitmap.createScaledBitmap(soft, (soft.width * scale).toInt(), (soft.height * scale).toInt(), true) else soft
                                val bytes = ByteArrayOutputStream()
                                small.compress(Bitmap.CompressFormat.JPEG, 70, bytes)
                                out = bytes.toByteArray()
                            }
                        } catch (_: Exception) {}
                        latch.countDown()
                    }
                    override fun onFailure(errorCode: Int) { latch.countDown() }
                })
            } catch (_: Exception) { latch.countDown() }
        }
        latch.await(5, TimeUnit.SECONDS)
        return out
    }
}
