package com.yanis.arc.watch

import android.content.Context
import com.yanis.arc.ai.SecureStore
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Qui a le droit de parler à YANIS par le Wi-Fi. Avant, tout appareil du même réseau était accepté sans code.
 * Maintenant : une montre inconnue affiche un numéro ; tu dis à YANIS « autorise la montre » ; elle est reconnue ensuite.
 * Rien à taper sur la montre. « Retire la montre » coupe tous les accès. Logique pure testable : [Gate].
 */
object WatchAccess {
    const val COOKIE = "yanis_montre"
    private const val KEY = "watch_cookie_secret"

    class Gate(private val number: () -> Int) {
        data class Waiting(val number: Int, val at: Long)
        sealed class Result {
            data class Approved(val number: Int) : Result()
            object Nobody : Result()
            object Several : Result()
        }
        private val waiting = LinkedHashMap<String, Waiting>()
        private var approvedPeer: String? = null
        private var approvedAt = 0L
        private var badTokens = 0
        private var lockedUntil = 0L

        private fun clean(now: Long) { waiting.entries.removeAll { now - it.value.at > WAIT_MS } }

        /** Un appareil inconnu demande la page : numéro à afficher, le même tant qu'il attend. */
        @Synchronized fun ask(peer: String, now: Long): Int {
            clean(now)
            val n = waiting[peer]?.number ?: number()
            if (peer in waiting || waiting.size < 8) waiting[peer] = Waiting(n, now)
            return n
        }

        /** Accord à la voix : seulement si un seul appareil attend, pour ne jamais autoriser le mauvais. */
        @Synchronized fun approve(now: Long): Result {
            clean(now)
            if (waiting.isEmpty()) return Result.Nobody
            if (waiting.size > 1) return Result.Several
            val (peer, w) = waiting.entries.first()
            approvedPeer = peer; approvedAt = now
            waiting.clear()
            return Result.Approved(w.number)
        }

        /** Vrai une seule fois, pour l'appareil autorisé et dans les deux minutes. */
        @Synchronized fun takeApproval(peer: String, now: Long): Boolean {
            val ok = approvedPeer == peer && now - approvedAt < APPROVAL_MS
            if (ok) approvedPeer = null
            return ok
        }

        /** Code à 6 chiffres (appli installée sur la montre) : dix erreurs bloquent les essais dix minutes. */
        @Synchronized fun tokenOk(given: String, expected: String, now: Long): Boolean {
            if (given.isEmpty() || now < lockedUntil) return false
            if (same(given, expected)) { badTokens = 0; return true }
            if (++badTokens >= 10) { badTokens = 0; lockedUntil = now + 600_000L }
            return false
        }

        @Synchronized fun reset() { waiting.clear(); approvedPeer = null }

        companion object { private const val WAIT_MS = 30_000L; private const val APPROVAL_MS = 120_000L }
    }

    fun same(a: String, b: String): Boolean = b.isNotEmpty() && MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    fun cookieValue(header: String): String = header.split(';').map { it.trim() }
        .firstOrNull { it.startsWith("$COOKIE=") }?.substringAfter('=').orEmpty()

    val gate = Gate { 10 + SecureRandom().nextInt(90) }

    fun secret(ctx: Context): String = SecureStore.load(ctx, KEY)?.takeIf { it.length == 64 } ?: newSecret(ctx)

    private fun newSecret(ctx: Context): String {
        val b = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return b.joinToString("") { "%02x".format(it) }.also { SecureStore.save(ctx, KEY, it) }
    }

    fun setCookie(ctx: Context): String = "$COOKIE=${secret(ctx)}; Path=/; Max-Age=31536000; HttpOnly"

    fun approve(ctx: Context): Pair<Boolean, String> = when (val r = gate.approve(System.currentTimeMillis())) {
        is Gate.Result.Approved -> true to "J'ai autorisé la montre qui affiche le numéro ${r.number}. Si ce n'est pas le vôtre, dites « retire la montre »."
        Gate.Result.Nobody -> false to (if (GearLocalServer.isRunning) "Aucune montre n'attend. Ouvrez la page YANIS sur la montre, puis redites-le."
            else "La liaison avec la montre est coupée sur ce téléphone.")
        Gate.Result.Several -> false to "Plusieurs appareils attendent en même temps, je n'autorise personne. Laissez seulement votre montre ouverte et redites-le."
    }

    fun revoke(ctx: Context): String {
        gate.reset(); newSecret(ctx); GearWatchPrefs.regenerateWatchToken(ctx)
        return "Plus aucune montre n'est autorisée. Pour remettre la vôtre, ouvrez sa page YANIS et dites « autorise la montre »."
    }

    /** Page de la montre inconnue : un numéro et la phrase à dire, rechargée toute seule. */
    fun waitingHtml(number: Int): String = """<!DOCTYPE html>
<html lang="fr"><head><meta charset="utf-8"/><meta http-equiv="refresh" content="4"/>
<meta name="viewport" content="width=360, height=360, user-scalable=no"/><title>YANIS</title>
<style>*{box-sizing:border-box;margin:0;padding:0}html,body{width:360px;height:360px;overflow:hidden;background:#000;color:#ECFCFF;font-family:sans-serif}
#w{width:360px;height:360px;display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;padding:44px}
#n{font-size:84px;font-weight:800;color:#7FE3FF;line-height:1.1}p{font-size:21px;line-height:1.35}</style></head>
<body><div id="w"><p>Dis à YANIS :</p><p><b>« autorise la montre »</b></p><div id="n">$number</div></div></body></html>"""
}
