package com.yanis.arc.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/* ============================================================
   YANIS — design system
   Traduction 1:1 des CSS variables du prototype web.
   Chaque concept web  ->  un YanisPalette ici.
   ============================================================ */

@Immutable
data class YanisPalette(
    val id: String,
    val name: String,
    val aiName: String,
    val brand: String,
    val bg0: Color,
    val bg1: Color,
    val bg2: Color,
    val accent: Color,     // --accent  (traits, lignes HUD)
    val accent2: Color,    // --accent-2
    val core: Color,       // --core    (énergie du réacteur)
    val core2: Color,
    val holo: Color,       // --holo
    val alert: Color,      // rouge télémesure
    val ink: Color,
    val inkDim: Color,
    val inkFaint: Color
) {
    val line: Color get() = accent.copy(alpha = 0.32f)
    val lineStrong: Color get() = accent.copy(alpha = 0.65f)
    val glow: Color get() = accent.copy(alpha = 0.30f)
    val panel: Color get() = bg2.copy(alpha = 0.55f)
    val panel2: Color get() = bg1.copy(alpha = 0.72f)
}

object Palettes {

    /** 01 — STARK CORE : le build de référence (noir / blanc / rouge / arc orange). */
    val StarkCore = YanisPalette(
        id = "stark-core", name = "STARK CORE", aiName = "Y.A.N.I.S.", brand = "STARK INDUSTRIES",
        bg0 = Color(0xFF000000), bg1 = Color(0xFF020304), bg2 = Color(0xFF060809),
        accent = Color(0xFFEFF4F9), accent2 = Color(0xFFFF7A1A),
        core = Color(0xFFBFE9FF), core2 = Color(0xFF6FD2FF),
        holo = Color(0xFF35C4FF), alert = Color(0xFFFF3B30),
        ink = Color(0xFFF8FBFF), inkDim = Color(0xFFC4D0DC), inkFaint = Color(0xFF8A99A8)
    )

    /** 02 — NEURAL CORE : IA militaire, densité d'information. */
    val EdithNeural = YanisPalette(
        id = "neural-core", name = "NEURAL CORE", aiName = "YANIS-9", brand = "YANIS TAC-OS",
        bg0 = Color(0xFF040507), bg1 = Color(0xFF080B10), bg2 = Color(0xFF0D141C),
        accent = Color(0xFFDFF2FF), accent2 = Color(0xFF63E0FF),
        core = Color(0xFFFF4D5E), core2 = Color(0xFFFF8090),
        holo = Color(0xFF63E0FF), alert = Color(0xFFFF4D5E),
        ink = Color(0xFFF4FAFF), inkDim = Color(0xFFA8BDD2), inkFaint = Color(0xFF788FA6)
    )

    /** 03 — AVENGERS COMMAND CENTER */
    val AvengersCommand = YanisPalette(
        id = "avengers-command", name = "AVENGERS COMMAND", aiName = "WARDEN", brand = "AVENGERS COMMAND",
        bg0 = Color(0xFF070D1A), bg1 = Color(0xFF0B1428), bg2 = Color(0xFF12213F),
        accent = Color(0xFFF5B841), accent2 = Color(0xFFFF5A5A),
        core = Color(0xFF5AA2FF), core2 = Color(0xFF8FD0FF),
        holo = Color(0xFF5AA2FF), alert = Color(0xFFFF5A5A),
        ink = Color(0xFFF7FAFF), inkDim = Color(0xFFB4C6E0), inkFaint = Color(0xFF8298B8)
    )

    /** 04 — QUANTUM FUTURE */
    val QuantumFuture = YanisPalette(
        id = "quantum-future", name = "QUANTUM FUTURE", aiName = "QUANTA", brand = "QUANTA DYNAMICS",
        bg0 = Color(0xFF07060F), bg1 = Color(0xFF0D0A1E), bg2 = Color(0xFF161134),
        accent = Color(0xFFA78BFA), accent2 = Color(0xFF22D3EE),
        core = Color(0xFFF0ABFC), core2 = Color(0xFFC4B5FD),
        holo = Color(0xFF22D3EE), alert = Color(0xFFF0ABFC),
        ink = Color(0xFFF7F4FF), inkDim = Color(0xFFB9B2DF), inkFaint = Color(0xFF8880B5)
    )

    /** 05 — IRON HUD */
    val IronHud = YanisPalette(
        id = "iron-hud", name = "IRON HUD", aiName = "ARC", brand = "STARK INDUSTRIES",
        bg0 = Color(0xFF0A0C10), bg1 = Color(0xFF10141B), bg2 = Color(0xFF1A2029),
        accent = Color(0xFFFF8A2A), accent2 = Color(0xFF58E6FF),
        core = Color(0xFFFFB347), core2 = Color(0xFFFF8A2A),
        holo = Color(0xFF58E6FF), alert = Color(0xFFFF5A3C),
        ink = Color(0xFFFAF8F4), inkDim = Color(0xFFBEBEB4), inkFaint = Color(0xFF8C8C82)
    )

    /** 06 — AVENGERS ULTRA PREMIUM */
    val AvengersUltra = YanisPalette(
        id = "avengers-ultra", name = "AVENGERS ULTRA", aiName = "Y.A.N.I.S. PRIME", brand = "AVENGERS INITIATIVE",
        bg0 = Color(0xFF050507), bg1 = Color(0xFF0C0C11), bg2 = Color(0xFF16161E),
        accent = Color(0xFFF0C96B), accent2 = Color(0xFFFF5A5A),
        core = Color(0xFF4FD8FF), core2 = Color(0xFF8FD0FF),
        holo = Color(0xFF4FD8FF), alert = Color(0xFFFF5A5A),
        ink = Color(0xFFFAF7F0), inkDim = Color(0xFFBCB9C2), inkFaint = Color(0xFF8A8792)
    )

    /** 00 — YANIS CORE : l'identité par défaut de l'assistant. */
    val YanisCore = YanisPalette(
        id = "yanis-core", name = "YANIS CORE", aiName = "YANIS", brand = "YANIS OS",
        bg0 = Color(0xFF03060A), bg1 = Color(0xFF070C12), bg2 = Color(0xFF0C141D),
        accent = Color(0xFFE4F3FF), accent2 = Color(0xFF2FD7FF),
        core = Color(0xFF9FE8FF), core2 = Color(0xFF3EC8FF),
        holo = Color(0xFF35D6FF), alert = Color(0xFFFF4D5E),
        ink = Color(0xFFF5FBFF), inkDim = Color(0xFFB4CAE0), inkFaint = Color(0xFF7E96AE)
    )

    val all = listOf(YanisCore, StarkCore, EdithNeural, AvengersCommand, QuantumFuture, IronHud, AvengersUltra)
}

/** Les 7 modes de personnalisation du brief. */
enum class YanisMode(val label: String) {
    NORMAL("NORMAL"), STEALTH("FURTIF"), COMMAND("COMMAND"),
    STARK("STARK"), AVENGERS("AVENGERS"), NIGHT("NUIT"), AI("AI MODE");

    fun apply(p: YanisPalette): YanisPalette = when (this) {
        NORMAL -> p
        STEALTH -> p.copy(
            accent = Color(0xFF8AA0AD), accent2 = Color(0xFF4D6A7A),
            core = Color(0xFF8AA0AD), core2 = Color(0xFF4D6A7A),
            ink = Color(0xFFB9C6CE), inkDim = Color(0xFF6B7A85)
        )
        COMMAND -> p.copy(accent = Color(0xFFF5B841), accent2 = Color(0xFFFF5A5A))
        STARK -> Palettes.StarkCore
        AVENGERS -> Palettes.AvengersUltra
        NIGHT -> p.copy(
            accent = Color(0xFFC98A3A), accent2 = Color(0xFF7FA8C0),
            core = Color(0xFFFFB067), core2 = Color(0xFFC98A3A),
            ink = Color(0xFFE4D6C2), inkDim = Color(0xFF8D7C68)
        )
        AI -> p.copy(accent = p.holo, accent2 = p.core, core = p.holo)
    }
}

val LocalYanis = staticCompositionLocalOf { Palettes.StarkCore }

/** Typographie : mono pour la donnée, sans condensée pour le display. */
val YanisMono = FontFamily.Monospace
val YanisSans = FontFamily.SansSerif

object YanisType {
    val display = TextStyle(fontFamily = YanisSans, fontWeight = FontWeight.Light, fontSize = 56.sp, letterSpacing = (-1).sp)
    val displaySm = TextStyle(fontFamily = YanisSans, fontWeight = FontWeight.Light, fontSize = 30.sp)
    val wordmark = TextStyle(fontFamily = YanisSans, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, letterSpacing = 5.sp)
    val label = TextStyle(fontFamily = YanisMono, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, letterSpacing = 1.6.sp)
    val labelSm = TextStyle(fontFamily = YanisMono, fontWeight = FontWeight.Bold, fontSize = 8.5.sp, letterSpacing = 1.0.sp)
    val data = TextStyle(fontFamily = YanisMono, fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 0.8.sp)
    val dataLg = TextStyle(fontFamily = YanisMono, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, letterSpacing = 0.8.sp)
}

@Composable
fun YanisTheme(
    palette: YanisPalette = Palettes.StarkCore,
    mode: YanisMode = YanisMode.NORMAL,
    content: @Composable () -> Unit
) {
    val p = remember(palette, mode) { mode.apply(palette) }
    val scheme = darkColorScheme(
        primary = p.accent, secondary = p.accent2, tertiary = p.core,
        background = p.bg0, surface = p.bg1, error = p.alert,
        onPrimary = p.bg0, onBackground = p.ink, onSurface = p.ink
    )
    CompositionLocalProvider(LocalYanis provides p) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            content = content
        )
    }
}

/* ---- Motion : les keyframes CSS -> AnimationSpec ---- */
object YanisMotion {
    const val SPIN_SLOW = 26_000       // .spin-cw
    const val SPIN_SLOWER = 44_000     // .spin-ccw
    const val SPIN_FAST = 9_000        // .spin-fast
    const val RADAR_SWEEP = 3_600      // .sweep
    const val BREATHE = 4_400          // @keyframes breathe
    const val SCAN = 6_500             // @keyframes scan
}
