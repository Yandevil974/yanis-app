package com.yanis.arc.accessibility

import android.content.Context
import com.yanis.arc.data.Gestures

/** Refait un geste appris, étape par étape, en vérifiant chaque écran. S'arrête et le dit dès qu'un bouton manque. Hors du fil principal. */
object GestureRunner {
    fun run(ctx: Context, g: Gestures.Gesture): Pair<Boolean, String> {
        g.steps.forEachIndexed { i, s ->
            if (!YanisControlService.isConnected()) return false to "Le contrôle de l'écran s'est coupé."
            if (YanisControlService.foregroundPackage() != s.pkg) {
                if (!YanisControlService.launch(s.pkg)) return false to "Je n'ai pas pu ouvrir l'appli du geste « ${g.name} »."
                if (!wait(10_000L) { YanisControlService.foregroundPackage() == s.pkg }) return false to "L'appli du geste « ${g.name} » ne s'est pas affichée."
                Thread.sleep(1_200)
            }
            if (s.kind == Gestures.Kind.STOP) return true to "Geste « ${g.name} » : je me suis arrêté avant « ${s.label.ifEmpty { "le dernier bouton" }} ». C'est à vous d'appuyer."
            var last = YanisControlService.Companion.Result(false, "")
            var scrolls = 0
            val from = android.os.SystemClock.elapsedRealtime()
            val done = wait(9_000L) {
                last = YanisControlService.perform(s)
                if (!last.ok && scrolls < 2 && android.os.SystemClock.elapsedRealtime() - from > 3_000L * (scrolls + 1)) { scrolls++; YanisControlService.nav("scroll_down") }
                last.ok || last.message.startsWith("STOP")
            }
            if (last.message.startsWith("STOP")) return true to "Geste « ${g.name} » : je me suis arrêté avant « ${last.message.removePrefix("STOP ")} ». C'est à vous d'appuyer."
            if (!done) return false to "Geste « ${g.name} » : arrêt à l'étape ${i + 1} sur ${g.steps.size}, je ne retrouve pas « ${s.label.ifEmpty { "le bouton" }} ». L'appli a peut-être changé ; il faudra me le remontrer."
            Thread.sleep(900)
        }
        return true to "Geste « ${g.name} » terminé."
    }

    private fun wait(ms: Long, ok: () -> Boolean): Boolean {
        val end = android.os.SystemClock.elapsedRealtime() + ms
        while (android.os.SystemClock.elapsedRealtime() < end) { if (ok()) return true; Thread.sleep(350) }
        return false
    }
}
