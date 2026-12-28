package com.yanis.arc.ui.hud

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yanis.arc.assistant.AssistantState
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Hologrammes au choix (maquettes « Noyau » et « Gardien » du 24/12/2026) : un pour l'accueil, un pour la conversation. */
object HoloLook {
    enum class Look(val title: String) { CURRENT("Actuel"), CORE("Noyau"), GUARDIAN("Gardien") }

    val home = MutableStateFlow(Look.CURRENT)
    val talk = MutableStateFlow(Look.CURRENT)
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("yanis_holo", Context.MODE_PRIVATE)

    fun parse(s: String?): Look = Look.entries.firstOrNull { it.name.equals(s, true) } ?: Look.CURRENT
    fun load(ctx: Context) { home.value = parse(prefs(ctx).getString("home", null)); talk.value = parse(prefs(ctx).getString("talk", null)) }

    /** [where] : home, talk, ou les deux. */
    fun set(ctx: Context, look: Look, where: String) {
        val e = prefs(ctx).edit()
        if (where != "talk") { home.value = look; e.putString("home", look.name) }
        if (where != "home") { talk.value = look; e.putString("talk", look.name) }
        e.apply()
    }

    /** Veille, écoute, réflexion, parole. */
    fun mode(s: AssistantState): Int = when (s) {
        AssistantState.LISTENING -> 1
        AssistantState.THINKING, AssistantState.EXECUTING -> 2
        AssistantState.SPEAKING -> 3
        else -> 0
    }
}

@Composable
fun Hologram3D(look: HoloLook.Look, mode: Int, level: Float, modifier: Modifier = Modifier, cut: Boolean = false, awake: Boolean = true, onFail: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember(look, cut) { HoloGlView(ctx, look == HoloLook.Look.GUARDIAN, cut, onFail) }
    DisposableEffect(owner, view) {
        val watch = LifecycleEventObserver { _, _ -> view.shown = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch); view.shown = false }
    }
    androidx.compose.runtime.key(view) { AndroidView(factory = { view }, modifier = modifier, update = { it.mode = mode; it.level = level; it.awake = awake }) }
}

/** Dessin par la carte graphique, sur son propre fil : l'écran et la voix ne l'attendent jamais. */
private class HoloGlView(ctx: Context, private val guardian: Boolean, private val cut: Boolean, private val onFail: () -> Unit) : TextureView(ctx), TextureView.SurfaceTextureListener {
    @Volatile var mode = 0
    @Volatile var level = 0f
    @Volatile var shown = true
    @Volatile var awake = true
    @Volatile private var w = 0
    @Volatile private var h = 0
    @Volatile private var painter: Painter? = null

    // cut : hologramme seul, fond transparent, pour le poser sur la photo.
    init { surfaceTextureListener = this; isOpaque = !cut }

    override fun onSurfaceTextureAvailable(s: SurfaceTexture, width: Int, height: Int) { w = width; h = height; painter = Painter(s).also { it.start() } }
    override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, width: Int, height: Int) { w = width; h = height }
    override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
    override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean {
        val p = painter; painter = null
        p?.alive = false
        runCatching { p?.join(500) }
        return p?.isAlive != true // encore occupé : il libère lui-même la surface en sortant
    }

    private class Prog(val id: Int) { private val at = HashMap<String, Int>(); fun u(n: String) = at.getOrPut(n) { GLES20.glGetUniformLocation(id, n) } }
    private class Target(val w: Int, val h: Int) { var tex = 0; var fbo = 0 }

    private inner class Painter(private val surface: SurfaceTexture) : Thread("yanis-holo") {
        @Volatile var alive = true
        private var display = EGL14.EGL_NO_DISPLAY
        private var context = EGL14.EGL_NO_CONTEXT
        private var window = EGL14.EGL_NO_SURFACE

        override fun run() {
            try { open(); paint() } catch (e: Throwable) {
                if (alive) { android.util.Log.w("YANIS", "Hologramme 3D indisponible : ${e.message}"); post { onFail() } }
            } finally { close() }
        }

        private fun open() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val v = IntArray(2); check(EGL14.eglInitialize(display, v, 0, v, 1)) { "EGL" }
            val conf = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE), 0, conf, 0, 1, n, 0) && n[0] > 0) { "configuration" }
            context = EGL14.eglCreateContext(display, conf[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            window = EGL14.eglCreateWindowSurface(display, conf[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, window, window, context)) { "contexte" }
        }

        private fun close() {
            if (display == EGL14.EGL_NO_DISPLAY) return
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
        }

        private fun text(name: String) = context().assets.open("holo/$name.frag").bufferedReader().use { it.readText() }
        private fun context(): Context = this@HoloGlView.context

        private fun program(fragment: String): Prog {
            val p = GLES20.glCreateProgram()
            for ((type, src) in listOf(GLES20.GL_VERTEX_SHADER to "attribute vec2 a;varying vec2 v;void main(){v=a*.5+.5;gl_Position=vec4(a,0.,1.);}", GLES20.GL_FRAGMENT_SHADER to fragment)) {
                val s = GLES20.glCreateShader(type); GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
                val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
                check(ok[0] != 0) { GLES20.glGetShaderInfoLog(s).take(300) }
                GLES20.glAttachShader(p, s)
            }
            GLES20.glBindAttribLocation(p, 0, "a"); GLES20.glLinkProgram(p)
            val ok = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0); check(ok[0] != 0) { "assemblage" }
            return Prog(p)
        }

        private fun texture(): Int {
            val t = IntArray(1); GLES20.glGenTextures(1, t, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
            for (k in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_CLAMP_TO_EDGE)
            for (k in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_LINEAR)
            return t[0]
        }

        private fun image(name: String): Int {
            val t = texture()
            val b = context().assets.open("holo/$name").use { BitmapFactory.decodeStream(it) } ?: error("image $name")
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0); b.recycle()
            return t
        }

        private fun target(w: Int, h: Int) = Target(maxOf(1, w), maxOf(1, h)).apply {
            tex = texture(); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, this.w, this.h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            val f = IntArray(1); GLES20.glGenFramebuffers(1, f, 0); fbo = f[0]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        }

        private fun drop(t: Target?) { if (t != null) { GLES20.glDeleteTextures(1, intArrayOf(t.tex), 0); GLES20.glDeleteFramebuffers(1, intArrayOf(t.fbo), 0) } }
        private fun into(t: Target?, w: Int, h: Int) { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t?.fbo ?: 0); GLES20.glViewport(0, 0, t?.w ?: w, t?.h ?: h) }
        private fun bind(at: Int, tex: Int, unit: Int) { GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex); GLES20.glUniform1i(at, unit) }
        private fun draw() = GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)

        private fun paint() {
            val scene = program(text(if (guardian) "gardien" else "noyau")); val blur = program(text("flou")); val last = program(text("fin"))
            val photo = if (guardian) image("gardien.jpg") else 0
            val maps = if (guardian) image("cartes.png") else 0
            val quad = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer().put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)).apply { position(0) }
            GLES20.glEnableVertexAttribArray(0); GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad)

            var full: Target? = null; var a: Target? = null; var b: Target? = null
            val color = COLORS[0].copyOf(); val mix = floatArrayOf(1f, 0f, 0f, 0f)
            var speed = SPEEDS[0]; var phase = 0f; var lv = 0f; var wake = 0f; var time = 0f
            var quality = 1f; var slow = 0; var before = System.nanoTime()
            var warm = 0
            while (alive) {
                // Encore caché (ouverture) : trois images pour se préparer, puis repos, pour laisser tourner les réacteurs.
                if (!shown || w < 8 || h < 8 || (!awake && warm++ >= 3)) { sleep(if (awake) 120 else 30); before = System.nanoTime(); continue }
                val start = System.nanoTime(); val raw = (start - before) / 1e9f; before = start
                val dt = min(.05f, raw); val m = mode.coerceIn(0, 3); val vw = w; val vh = h
                // Trop lent : on baisse la finesse plutôt que la fluidité.
                if (m != 0 && raw > .030f && raw < .3f) slow++ else slow = maxOf(0, slow - 1)
                if (slow > 40 && quality > .5f) { quality -= .17f; slow = 0 }
                val scale = min(1f, kotlin.math.sqrt(MAX_PIXELS / (vw.toFloat() * vh))) * quality
                val rw = (vw * scale).toInt(); val rh = (vh * scale).toInt()
                if (full == null || full.w != rw || full.h != rh) {
                    drop(full); drop(a); drop(b); full = target(rw, rh); a = target(rw / 4, rh / 4); b = target(rw / 4, rh / 4)
                }
                val k = 1f - exp(-dt * 5f)
                for (i in 0..2) color[i] += (COLORS[m][i] - color[i]) * k
                for (i in 0..3) mix[i] += ((if (i == m) 1f else 0f) - mix[i]) * k
                speed += (SPEEDS[m] - speed) * k; phase += dt * speed; time = (time + dt) % 1000f
                lv += (level.coerceIn(0f, 1f) * REACT[m] - lv) * min(1f, dt * 14f); wake = if (awake) min(1f, wake + dt / 2.4f) else 0f

                GLES20.glUseProgram(scene.id); into(full, vw, vh)
                GLES20.glUniform2f(scene.u("uSize"), rw.toFloat(), rh.toFloat())
                GLES20.glUniform2f(scene.u("uTilt"), sin(time * .45f) * .6f, sin(time * .33f + 1f) * .4f)
                GLES20.glUniform1f(scene.u("uTime"), time); GLES20.glUniform1f(scene.u("uPhase"), phase)
                GLES20.glUniform1f(scene.u("uLevel"), lv); GLES20.glUniform1f(scene.u("uWake"), wake)
                GLES20.glUniform4f(scene.u("uMode"), mix[0], mix[1], mix[2], mix[3]); GLES20.glUniform3f(scene.u("uColor"), color[0], color[1], color[2])
                GLES20.glUniform1f(scene.u("uCut"), if (cut) 1f else 0f)
                if (guardian) { bind(scene.u("uImg"), photo, 0); bind(scene.u("uMap"), maps, 1) }
                draw()
                GLES20.glUseProgram(blur.id)
                fun pass(src: Target, dst: Target, x: Float, y: Float, cut: Float) {
                    into(dst, vw, vh); bind(blur.u("uT"), src.tex, 0)
                    GLES20.glUniform2f(blur.u("uD"), x / dst.w, y / dst.h); GLES20.glUniform1f(blur.u("uS"), cut); draw()
                }
                pass(full, a!!, 1.4f, 0f, .5f); pass(a, b!!, 0f, 1.4f, 0f); pass(b, a, 2.8f, 0f, 0f); pass(a, b, 0f, 2.8f, 0f)
                into(null, vw, vh); GLES20.glUseProgram(last.id); bind(last.u("uT"), full.tex, 0); bind(last.u("uB"), b.tex, 1)
                GLES20.glUniform1f(last.u("uF"), if (guardian) .34f else .85f); GLES20.glUniform1f(last.u("uCut"), if (cut) 1f else 0f); draw()
                EGLExt.eglPresentationTimeANDROID(display, window, System.nanoTime())
                if (!EGL14.eglSwapBuffers(display, window)) { if (alive) error("affichage perdu"); return }
                // Au repos, trente images par seconde suffisent et ménagent la batterie.
                val left = (if (m == 0) 33L else 15L) - (System.nanoTime() - start) / 1_000_000L
                if (left > 1) sleep(left)
            }
        }
    }

    private companion object {
        const val MAX_PIXELS = 1_100_000f
        val COLORS = arrayOf(floatArrayOf(.18f, .49f, 1f), floatArrayOf(.21f, .90f, 1f), floatArrayOf(.62f, .48f, 1f), floatArrayOf(1f, .68f, .20f))
        val SPEEDS = floatArrayOf(.22f, .5f, 1.7f, .75f)
        val REACT = floatArrayOf(.08f, .9f, .2f, 1f)
    }
}
