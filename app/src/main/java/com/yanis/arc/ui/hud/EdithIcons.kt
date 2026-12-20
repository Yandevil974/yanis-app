package com.yanis.arc.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.EdithApp
import com.yanis.arc.ui.theme.LocalYanis

enum class EdithGlyph {
    ASSISTANT, PHONE, MESSAGE, CONTACTS, SETTINGS, BATTERY, WIFI, LAMPE,
    BROWSER, MAIL, WHATSAPP, AI, LOCK, CAMERA, GALLERY, CALC, MAPS, WAZE,
    COMPAS, UBER, WEATHER, TV, SOUND, WALLET, SPOTIFY, MUSIC, NETFLIX, SUNO, APPS_GRID,
    // v13 : 10 glyphes supplémentaires dessinés au trait cyan
    CLOCK, CALENDAR, NOTES, STORE, CLOUD, GAME, SOCIAL, BANK, TOOL, SFR,
    // v15 : dock bas de l'hologramme en icônes EDITH (plus d'emojis natifs)
    FOLDER, SEARCH,
    // v38 : les 12 dernières applis sans glyphe (couverture 97/97)
    MICROSOFT, SAMSUNG, AQUATEMP, ARDOODLE, ENKI, FATSECRET, HEARING,
    AVOCAT, LOVESPOUSE, LOTUS, REMOTE, SHOPPING
}

fun glyphFor(app: EdithApp): EdithGlyph {
    val l = app.label.uppercase()
    // v12 : label normalisé SANS ponctuation ("Y.A.N.I.S." -> "YANIS")
    val ln = l.replace(Regex("[^A-Z]"), "")
    val p = app.packages.joinToString(" ").lowercase()
    return when {
        app.packages == listOf("lock") -> EdithGlyph.LOCK
        app.packages == listOf("torch") -> EdithGlyph.LAMPE
        "BATTERY" in l -> EdithGlyph.BATTERY
        "WI-FI" in l || "WIFI" in l -> EdithGlyph.WIFI
        "LAMPE" in l -> EdithGlyph.LAMPE
        "PARAM" in l -> EdithGlyph.SETTINGS
        // v12 : CAMÉRA AVANT ASSISTANT sinon "Camera Assistant" prendait la tête d'assistant
        "APPAREIL PHOTO" in l || "CAMÉRA" in l || "CAMERA" in l || "camera" in p -> EdithGlyph.CAMERA
        // v12 : ALEXA = assistant vocal
        // v13 : "VOICE ACCESS" = assistance vocale ; "Edge Gallery" = galerie
        "ASSISTANT" in l || "BIXBY" in l || "ALEXA" in l || "VOICE" in l -> EdithGlyph.ASSISTANT
        // v12 : SON AVANT TÉLÉPHONE sinon "Sonnerie Téléphone" prendait le combiné
        "SONNERIE" in l || "sondo" in p || "SONO" in l -> EdithGlyph.SOUND
        "TÉLÉPHONE" in l || "PHONE" in l || "APPEL" in l -> EdithGlyph.PHONE
        "MESSAGE" in l || "SMS" in l -> EdithGlyph.MESSAGE
        "CONTACT" in l -> EdithGlyph.CONTACTS
        // v12 : l'appli "Google" (recherche) prend le globe navigateur
        "NAVIGATEUR" in l || "BRAVE" in l || "chrome" in p || l == "GOOGLE" -> EdithGlyph.BROWSER
        "MAIL" in l || "gmail" in p || "outlook" in p -> EdithGlyph.MAIL
        // v12 : MESSENGER (label) et orca (package Facebook Messenger)
        "WHATSAPP" in l || "telegram" in p || "messenger" in p || "MESSENGER" in l
                || "orca" in p -> EdithGlyph.WHATSAPP
        // v12 : ELIOTT (label ou package) et Y.A.N.I.S. lui-même = glyphes IA
        // v14 : JARVIS (clin d'œil Iron Man) aussi
        "GEMINI" in l || "chatgpt" in p || "claude" in p || "melba" in p
                || "copilot" in p || "elliott" in p || "eliott" in p
                || "ELIOTT" in l || "YANIS" in ln || "JARVIS" in l
                || "META AI" in l -> EdithGlyph.AI
        "GALERIE" in l || "GALLERY" in l || "photos" in p -> EdithGlyph.GALLERY
        "CALCUL" in l -> EdithGlyph.CALC
        "MAPS" in l || "carte" in l -> EdithGlyph.MAPS
        "WAZE" in l -> EdithGlyph.WAZE
        "COMPAS" in l || "GPS" in l || "BOUSSOLE" in l -> EdithGlyph.COMPAS
        // v13 : Ford = voiture, même glyphe qu'Uber
        "UBER" in l || "TAXI" in l || "FORD" in l || "lyft" in p -> EdithGlyph.UBER
        "MÉTÉO" in l || "weather" in p -> EdithGlyph.WEATHER
        // v12 : NETFLIX (label) AVANT TV, sinon le glyphe NETFLIX était mort
        "NETFLIX" in l || "VIDÉO" in l -> EdithGlyph.NETFLIX
        // v13 : lecteurs vidéo et chaînes TV (PJ PLAYER, RMC+, Muvio)
        "SFR TV" in l || "TV" in l || "PLAYER" in l || "RMC" in l || "MUVIO" in l
                || "netflix" in p || "disney" in p
                || "prime" in p || "molotov" in p -> EdithGlyph.TV
        "WALLET" in l || "pay" in p || "carte bancaire" in l -> EdithGlyph.WALLET
        // v13 : banque / identité / authentification
        "BANXO" in l || "BANQUE" in l || "BOURSORAMA" in l || "IDENTITÉ" in l
                || "AUTHENTICATOR" in l -> EdithGlyph.BANK
        "SPOTIFY" in l || "deezer" in p -> EdithGlyph.SPOTIFY
        // v13 : KaraFun et DJ = musique
        "MUSIC" in l || "MUSIQUE" in l || "KARA" in l || l.startsWith("DJ ") -> EdithGlyph.MUSIC
        // v12 : transcription vocale = micro
        "SUNO" in l || "STUDIO" in l || "musiclab" in p || "TRANSCRIPTION" in l -> EdithGlyph.SUNO
        // ---- v13 : nouveaux glyphes ----
        "HORLOGE" in l || "CLOCK" in l || "SLEEP" in l -> EdithGlyph.CLOCK
        "AGENDA" in l || "CALENDRIER" in l || "CALENDAR" in l -> EdithGlyph.CALENDAR
        "NOTES" in l || "CLIPBOARD" in l || "WORD" in l || "ACROBAT" in l
                || "reader" in p -> EdithGlyph.NOTES
        // v13 : nuage AVANT SFR sinon "SFR Cloud" prendrait le losange SFR
        "CLOUD" in l || "CONNECT" in l -> EdithGlyph.CLOUD
        "SFR" in l || "NPERF" in l -> EdithGlyph.SFR
        "STORE" in l || "ALIEXPRESS" in l || "HOTMART" in l || "ZEEPBOX" in l
                || "vending" in p -> EdithGlyph.STORE
        "GAMING" in l || "GAME" in l -> EdithGlyph.GAME
        "FACEBOOK" in l || "INSTAGRAM" in l || "BITMOJI" in l || "SNAPCHAT" in l
                || "TIKTOK" in l -> EdithGlyph.SOCIAL
        "GOOD LOCK" in l || "ASTUCES" in l || "MAINTENANCE" in l || "MODES" in l
                || "ENHANCE" in l || "PENTASTIC" in l || "GBOARD" in l
                || "KEYBOARD" in l -> EdithGlyph.TOOL
        "DOSSIER" in l || "SÉCURISÉ" in l || "knox" in p -> EdithGlyph.LOCK
        // v15 : gestionnaire de fichiers et recherche
        "FICHIERS" in l || "FILES" in l || "myfiles" in p -> EdithGlyph.FOLDER
        "RECHERCHE" in l || "SEARCH" in l -> EdithGlyph.SEARCH
        // ---- v38 : les 12 dernières applis sans glyphe dédié ----
        // (en fin de chaîne : aucune règle ci-dessus ne les capture, vérifié par audit v15)
        l == "MICROSOFT" -> EdithGlyph.MICROSOFT
        l == "SAMSUNG" -> EdithGlyph.SAMSUNG
        "AQUA TEMP" in l -> EdithGlyph.AQUATEMP
        "DOODLE" in l -> EdithGlyph.ARDOODLE
        "ENKI" in l -> EdithGlyph.ENKI
        "FATSECRET" in l -> EdithGlyph.FATSECRET
        "HEARING" in l -> EdithGlyph.HEARING
        "AVOCAT" in l -> EdithGlyph.AVOCAT
        "LOVE SPOUSE" in l -> EdithGlyph.LOVESPOUSE
        "MASSAGE" in l -> EdithGlyph.LOTUS
        "SMARTCONTROL" in l -> EdithGlyph.REMOTE
        "WYYIDE" in l -> EdithGlyph.SHOPPING
        else -> EdithGlyph.APPS_GRID
    }
}

/**
 * v38 — couleur de MARQUE par appli (palette validée par Yanis le 2026-09-15).
 * Renvoie [Color.Unspecified] quand la marque n'est pas connue : l'appelant
 * retombe alors sur l'accent EDITH (cyan) ou sur sa propre palette de repli.
 * Le dessin des glyphes reste inchangé — seule la couleur d'accent varie.
 */
fun brandAccentFor(app: EdithApp): Color {
    val l = app.label.uppercase()
    val p = app.packages.joinToString(" ").lowercase()
    return when {
        // — les 12 nouveaux glyphes v38 —
        l == "MICROSOFT" -> Color(0xFF00A4EF)
        l == "SAMSUNG" -> Color(0xFF5B8DFF)
        "AQUA TEMP" in l -> Color(0xFF22D3C5)
        "DOODLE" in l -> Color(0xFFF05CE8)
        "ENKI" in l -> Color(0xFF9D7BFF)
        "FATSECRET" in l -> Color(0xFF82E04C)
        "HEARING" in l -> Color(0xFFFF9430)
        "AVOCAT" in l -> Color(0xFFFFC531)
        "LOVE SPOUSE" in l -> Color(0xFFFF4D5E)
        "MASSAGE" in l -> Color(0xFFFFA8C9)
        "SMARTCONTROL" in l -> Color(0xFFE8EEF6)
        "WYYIDE" in l -> Color(0xFF2FE08D)
        // — autres marques connues (fini le tout-bleu) —
        "WHATSAPP" in l || "whatsapp" in p -> Color(0xFF25D366)
        "telegram" in p -> Color(0xFF2AABEE)
        "MESSENGER" in l || "orca" in p -> Color(0xFF00B2FF)
        "FACEBOOK" in l -> Color(0xFF1877F2)
        "INSTAGRAM" in l -> Color(0xFFE1306C)
        "BITMOJI" in l -> Color(0xFFFFD200)
        "NETFLIX" in l || "netflix" in p -> Color(0xFFE50914)
        "SPOTIFY" in l || "spotify" in p -> Color(0xFF1DB954)
        "YOUTUBE" in l || "youtube" in p -> Color(0xFFFF3D3D)
        "chatgpt" in p -> Color(0xFF10A37F)
        "claude" in p -> Color(0xFFD97757)
        "GEMINI" in l -> Color(0xFF4E86FF)
        "copilot" in p -> Color(0xFF00A4EF)
        "META AI" in l || "melba" in p -> Color(0xFFA855F7)
        "JARVIS" in l -> Color(0xFFFFD84D)
        "BRAVE" in l -> Color(0xFFFB542B)
        l == "GOOGLE" || "chrome" in p -> Color(0xFF4285F4)
        "gmail" in p -> Color(0xFFEA4335)
        "WAZE" in l -> Color(0xFF33CCFF)
        "UBER" in l -> Color(0xFF06C167)
        "FORD" in l -> Color(0xFF4A7DFF)
        "SFR" in l || "com.sfr" in p -> Color(0xFFFF3B4E)
        "ALIEXPRESS" in l -> Color(0xFFFF4747)
        "HOTMART" in l -> Color(0xFFF76B1C)
        "ACROBAT" in l || "adobe" in p -> Color(0xFFFF3B30)
        "AUTHENTICATOR" in l -> Color(0xFF4285F4)
        "BANXO" in l -> Color(0xFFFF6D00)
        "bitpay" in p -> Color(0xFFF7931A)
        "KARAFUN" in l -> Color(0xFFFF2D95)
        l.startsWith("DJ ") -> Color(0xFFFFD700)
        "PLAY STORE" in l || "vending" in p -> Color(0xFF34A853)
        else -> Color.Unspecified
    }
}

/**
 * v38 — accent complet : couleur de marque si connue, sinon [fallback]
 * (ex. la palette multi-couleurs v26.5 des puces de l'hologramme).
 */
fun accentFor(app: EdithApp, fallback: Color = Color.Unspecified): Color {
    val b = brandAccentFor(app)
    return if (b != Color.Unspecified) b else fallback
}

/** Cadre EDITH cyan carré-biseauté contenant le glyphe. */
@Composable
fun EdithIcon(
    glyph: EdithGlyph,
    modifier: Modifier = Modifier.size(40.dp),
    accent: Color = Color.Unspecified,
    frame: Boolean = true
) {
    val y = LocalYanis.current
    val color = if (accent != Color.Unspecified) accent else y.holo
    Box(
        modifier
            .then(
                if (frame) Modifier
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF0A1824), Color(0xFF03080D))),
                        RoundedCornerShape(3.dp)
                    )
                    .border(1.dp, color.copy(alpha = .75f), RoundedCornerShape(3.dp))
                    .padding(5.dp)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val cx = w/2f; val cy = h/2f
            val s = minOf(w,h)*0.85f
            // v14 : épaisseurs PROPORTIONNELLES à la taille du glyphe.
            // Avant : 1.5 px BRUT -> trait quasi invisible sur l'écran haute
            // densité du Z Fold 5, et trop épais relative­ment aux petites tailles.
            val strokeW = s * 0.060f
            val strokeT = s * 0.042f
            val ch = minOf(w,h)*0.20f
            // chamfer
            drawPath(Path().apply {
                moveTo(w-ch, 0f); lineTo(w, ch); lineTo(w, 0f); close()
            }, color.copy(alpha = .9f))
            drawLine(color.copy(alpha = .5f), Offset(0f,0f), Offset(w,0f), strokeWidth = s*0.025f)
            drawCircle(color.copy(alpha=.5f), s*0.030f, center = Offset(w*0.07f,h*0.07f))
            drawCircle(color.copy(alpha=.5f), s*0.030f, center = Offset(w*0.93f,h*0.93f))
            val ox = cx - s/2f; val oy = cy - s/2f
            fun O(dx: Float, dy: Float) = Offset(ox+s*dx, oy+s*dy)

            when (glyph) {
                EdithGlyph.ASSISTANT -> {
                    drawOval(color, O(0.37f,0.26f), Size(s*0.26f,s*0.32f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.22f,0.58f), Size(s*0.56f,s*0.28f), style=Stroke(strokeW))
                }
                EdithGlyph.PHONE -> {
                    drawRoundRect(color, O(0.36f,0.22f), Size(s*0.28f,s*0.56f), cornerRadius = CornerRadius(s*0.08f), style=Stroke(strokeW))
                    drawLine(color, O(0.46f,0.70f), O(0.54f,0.70f), strokeWidth=strokeT)
                }
                EdithGlyph.MESSAGE -> {
                    drawRoundRect(color, O(0.17f,0.26f), Size(s*0.66f,s*0.44f), cornerRadius = CornerRadius(s*0.10f), style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.40f,oy+s*0.70f); lineTo(ox+s*0.48f,oy+s*0.82f); lineTo(ox+s*0.54f,oy+s*0.70f); close()
                    }, color, style=Stroke(strokeW))
                    listOf(0.32f, 0.50f, 0.68f).forEach { dx -> drawCircle(color, s*0.045f, center=O(dx,0.48f)) }
                }
                EdithGlyph.CONTACTS -> {
                    drawCircle(color, s*0.14f, center=O(0.5f,0.42f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.22f,0.56f), Size(s*0.56f,s*0.28f), style=Stroke(strokeW))
                }
                EdithGlyph.SETTINGS -> {
                    drawCircle(color, s*0.12f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    for (i in 0..7) {
                        val a = Math.toRadians(i*45.0)
                        drawRect(color, O(0.45f+0.24f*kotlin.math.cos(a).toFloat()-0.05f, 0.5f+0.24f*kotlin.math.sin(a).toFloat()-0.05f),
                            Size(s*0.10f,s*0.10f), style=Stroke(strokeW))
                    }
                }
                EdithGlyph.BATTERY -> {
                    drawRoundRect(color, O(0.20f,0.36f), Size(s*0.54f,s*0.28f), cornerRadius=CornerRadius(2f), style=Stroke(strokeW))
                    drawRect(color, O(0.74f,0.43f), Size(s*0.08f,s*0.14f), style=Stroke(strokeW))
                    drawRect(color, O(0.24f,0.40f), Size(s*0.38f,s*0.20f))
                }
                EdithGlyph.WIFI -> {
                    drawCircle(color, s*0.050f, center=O(0.5f,0.72f))
                    drawArc(color, 210f, 120f, false, O(0.26f,0.48f), Size(s*0.48f,s*0.48f), style=Stroke(strokeW))
                    drawArc(color, 210f, 120f, false, O(0.14f,0.36f), Size(s*0.72f,s*0.72f), style=Stroke(strokeW))
                }
                EdithGlyph.LAMPE -> {
                    drawRect(color, O(0.40f,0.60f), Size(s*0.20f,s*0.14f), style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.32f,oy+s*0.60f); lineTo(ox+s*0.68f,oy+s*0.60f); lineTo(ox+s*0.85f,oy+s*0.20f); lineTo(ox+s*0.15f,oy+s*0.20f); close()
                    }, color, style=Stroke(strokeW))
                }
                EdithGlyph.BROWSER -> {
                    drawCircle(color, s*0.30f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    drawLine(color, O(0.20f,0.5f), O(0.80f,0.5f), strokeWidth=strokeW)
                    drawLine(color, O(0.5f,0.20f), O(0.5f,0.80f), strokeWidth=strokeW)
                }
                EdithGlyph.MAIL -> {
                    drawRect(color, O(0.18f,0.30f), Size(s*0.64f,s*0.40f), style=Stroke(strokeW))
                    drawLine(color, O(0.18f,0.30f), O(0.5f,0.5f), strokeWidth=strokeW)
                    drawLine(color, O(0.5f,0.5f), O(0.82f,0.30f), strokeWidth=strokeW)
                }
                EdithGlyph.WHATSAPP -> {
                    drawRoundRect(color, O(0.20f,0.24f), Size(s*0.60f,s*0.44f), cornerRadius=CornerRadius(s*0.16f), style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.40f,oy+s*0.68f); lineTo(ox+s*0.48f,oy+s*0.80f); lineTo(ox+s*0.58f,oy+s*0.68f); close()
                    }, color, style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.38f,oy+s*0.42f); lineTo(ox+s*0.48f,oy+s*0.50f); lineTo(ox+s*0.58f,oy+s*0.38f)
                    }, color, style=Stroke(strokeW))
                }
                EdithGlyph.AI -> {
                    listOf(O(0.30f,0.38f), O(0.70f,0.38f), O(0.5f,0.68f)).forEach { drawCircle(color, s*0.07f, center=it, style=Stroke(strokeW)) }
                    drawLine(color, O(0.30f,0.38f), O(0.70f,0.38f), strokeWidth=strokeT)
                    drawLine(color, O(0.30f,0.38f), O(0.5f,0.68f), strokeWidth=strokeT)
                    drawLine(color, O(0.70f,0.38f), O(0.5f,0.68f), strokeWidth=strokeT)
                }
                EdithGlyph.LOCK -> {
                    drawRoundRect(color, O(0.28f,0.44f), Size(s*0.44f,s*0.32f), cornerRadius=CornerRadius(3f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.36f,0.22f), Size(s*0.28f,s*0.28f), style=Stroke(strokeW))
                }
                EdithGlyph.CAMERA -> {
                    drawRect(color, O(0.18f,0.30f), Size(s*0.64f,s*0.40f), style=Stroke(strokeW))
                    drawCircle(color, s*0.18f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    drawCircle(color, s*0.10f, center=O(0.5f,0.5f), style=Stroke(strokeT))
                    drawCircle(color, s*0.06f, center=O(0.5f,0.5f))
                }
                EdithGlyph.GALLERY -> {
                    drawRect(color, O(0.18f,0.30f), Size(s*0.64f,s*0.40f), style=Stroke(strokeW))
                    drawCircle(color, s*0.07f, center=O(0.64f,0.42f))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.20f,oy+s*0.68f); lineTo(ox+s*0.40f,oy+s*0.46f); lineTo(ox+s*0.56f,oy+s*0.60f); lineTo(ox+s*0.80f,oy+s*0.44f); lineTo(ox+s*0.80f,oy+s*0.68f); close()
                    }, color, style=Stroke(strokeW))
                }
                EdithGlyph.CALC -> {
                    drawRoundRect(color, O(0.24f,0.20f), Size(s*0.52f,s*0.60f), cornerRadius=CornerRadius(3f), style=Stroke(strokeW))
                    drawRect(color, O(0.28f,0.24f), Size(s*0.44f,s*0.12f), style=Stroke(strokeW))
                    for (r in 0..1) for (c in 0..2) drawRect(color, O(0.30f+c*0.14f, 0.52f+r*0.14f), Size(s*0.10f,s*0.10f), style=Stroke(strokeT))
                }
                EdithGlyph.MAPS -> {
                    drawPath(Path().apply {
                        moveTo(ox+s*0.5f,oy+s*0.78f); lineTo(ox+s*0.30f,oy+s*0.48f);
                        quadraticBezierTo(ox+s*0.30f,oy+s*0.22f, ox+s*0.5f,oy+s*0.22f);
                        quadraticBezierTo(ox+s*0.70f,oy+s*0.22f, ox+s*0.70f,oy+s*0.48f); close()
                    }, color, style=Stroke(strokeW))
                    drawCircle(color, s*0.08f, center=O(0.5f,0.40f))
                }
                EdithGlyph.WAZE -> {
                    drawCircle(color, s*0.28f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.40f,oy+s*0.72f); lineTo(ox+s*0.5f,oy+s*0.82f); lineTo(ox+s*0.60f,oy+s*0.72f); close()
                    }, color, style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.58f,oy+s*0.50f); lineTo(ox+s*0.38f,oy+s*0.44f); lineTo(ox+s*0.44f,oy+s*0.50f); lineTo(ox+s*0.38f,oy+s*0.56f); close()
                    }, color)
                }
                EdithGlyph.COMPAS -> {
                    drawCircle(color, s*0.30f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.5f,oy+s*0.25f); lineTo(ox+s*0.44f,oy+s*0.5f); lineTo(ox+s*0.5f,oy+s*0.75f); lineTo(ox+s*0.56f,oy+s*0.5f); close()
                    }, color)
                }
                EdithGlyph.UBER -> {
                    drawPath(Path().apply {
                        moveTo(ox+s*0.20f,oy+s*0.56f); lineTo(ox+s*0.32f,oy+s*0.40f);
                        lineTo(ox+s*0.64f,oy+s*0.40f); lineTo(ox+s*0.80f,oy+s*0.56f);
                        lineTo(ox+s*0.80f,oy+s*0.68f); lineTo(ox+s*0.20f,oy+s*0.68f); close()
                    }, color, style=Stroke(strokeW))
                    drawCircle(color, s*0.07f, center=O(0.34f,0.68f), style=Stroke(strokeW))
                    drawCircle(color, s*0.07f, center=O(0.68f,0.68f), style=Stroke(strokeW))
                }
                EdithGlyph.WEATHER -> {
                    drawCircle(color, s*0.16f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    for (i in 0..7) {
                        val a = Math.toRadians(i*45.0)
                        val c1 = kotlin.math.cos(a).toFloat(); val s1 = kotlin.math.sin(a).toFloat()
                        drawLine(color, O(0.5f+0.22f*c1, 0.5f+0.22f*s1), O(0.5f+0.32f*c1, 0.5f+0.32f*s1), strokeWidth=strokeW)
                    }
                }
                EdithGlyph.TV -> {
                    drawRoundRect(color, O(0.18f,0.28f), Size(s*0.64f,s*0.44f), cornerRadius=CornerRadius(2f), style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.42f,oy+s*0.36f); lineTo(ox+s*0.58f,oy+s*0.50f); lineTo(ox+s*0.42f,oy+s*0.64f); close()
                    }, color)
                }
                EdithGlyph.SOUND -> {
                    drawCircle(color, s*0.050f, center=O(0.5f,0.70f))
                    drawArc(color, -60f, 120f, false, O(0.12f,0.28f), Size(s*0.76f,s*0.76f), style=Stroke(strokeW))
                    drawArc(color, -60f, 120f, false, O(0.24f,0.42f), Size(s*0.52f,s*0.52f), style=Stroke(strokeT))
                }
                EdithGlyph.WALLET -> {
                    drawRoundRect(color, O(0.16f,0.30f), Size(s*0.68f,s*0.40f), cornerRadius=CornerRadius(3f), style=Stroke(strokeW))
                    drawRect(color, O(0.16f,0.46f), Size(s*0.68f,s*0.08f))
                    drawRect(color, O(0.26f,0.56f), Size(s*0.14f,s*0.10f), style=Stroke(strokeW))
                }
                EdithGlyph.SPOTIFY -> {
                    drawCircle(color, s*0.28f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    drawArc(color, 200f, 140f, false, O(0.30f,0.36f), Size(s*0.40f,s*0.28f), style=Stroke(strokeW))
                    drawArc(color, 200f, 140f, false, O(0.34f,0.39f), Size(s*0.32f,s*0.22f), style=Stroke(strokeT))
                }
                EdithGlyph.MUSIC -> {
                    drawLine(color, O(0.48f,0.24f), O(0.48f,0.66f), strokeWidth=strokeW)
                    drawLine(color, O(0.48f,0.24f), O(0.70f,0.18f), strokeWidth=strokeW)
                    drawCircle(color, s*0.10f, center=O(0.42f,0.68f), style=Stroke(strokeW))
                    drawCircle(color, s*0.08f, center=O(0.72f,0.60f), style=Stroke(strokeW))
                }
                EdithGlyph.NETFLIX -> {
                    drawRect(color, O(0.20f,0.26f), Size(s*0.60f,s*0.48f), style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.40f,oy+s*0.36f); lineTo(ox+s*0.66f,oy+s*0.50f); lineTo(ox+s*0.40f,oy+s*0.64f); close()
                    }, color)
                }
                EdithGlyph.SUNO -> {
                    drawCircle(color, s*0.10f, center=O(0.5f,0.38f), style=Stroke(strokeW))
                    drawLine(color, O(0.5f,0.48f), O(0.5f,0.68f), strokeWidth=strokeW)
                    drawLine(color, O(0.36f,0.56f), O(0.64f,0.56f), strokeWidth=strokeW)
                    drawLine(color, O(0.30f,0.74f), O(0.70f,0.74f), strokeWidth=strokeW)
                }
                // ---- v13 : 10 glyphes supplémentaires ----
                EdithGlyph.CLOCK -> {
                    drawCircle(color, s*0.30f, center=O(0.5f,0.5f), style=Stroke(strokeW))
                    drawLine(color, O(0.5f,0.5f), O(0.5f,0.30f), strokeWidth=strokeW)
                    drawLine(color, O(0.5f,0.5f), O(0.66f,0.56f), strokeWidth=strokeW)
                    drawLine(color, O(0.5f,0.20f), O(0.5f,0.24f), strokeWidth=strokeT)
                    drawLine(color, O(0.80f,0.5f), O(0.76f,0.5f), strokeWidth=strokeT)
                    drawLine(color, O(0.5f,0.80f), O(0.5f,0.76f), strokeWidth=strokeT)
                    drawLine(color, O(0.20f,0.5f), O(0.24f,0.5f), strokeWidth=strokeT)
                }
                EdithGlyph.CALENDAR -> {
                    drawRoundRect(color, O(0.20f,0.26f), Size(s*0.60f,s*0.50f), cornerRadius=CornerRadius(2f), style=Stroke(strokeW))
                    drawLine(color, O(0.20f,0.40f), O(0.80f,0.40f), strokeWidth=strokeW)
                    drawLine(color, O(0.35f,0.20f), O(0.35f,0.30f), strokeWidth=strokeW)
                    drawLine(color, O(0.65f,0.20f), O(0.65f,0.30f), strokeWidth=strokeW)
                    for (r in 0..1) for (c in 0..2)
                        drawRect(color, O(0.30f+c*0.15f, 0.50f+r*0.13f), Size(s*0.09f,s*0.07f), style=Stroke(strokeT))
                }
                EdithGlyph.NOTES -> {
                    drawPath(Path().apply {
                        moveTo(ox+s*0.26f,oy+s*0.22f); lineTo(ox+s*0.62f,oy+s*0.22f)
                        lineTo(ox+s*0.74f,oy+s*0.34f); lineTo(ox+s*0.74f,oy+s*0.78f)
                        lineTo(ox+s*0.26f,oy+s*0.78f); close()
                    }, color, style=Stroke(strokeW))
                    drawLine(color, O(0.62f,0.22f), O(0.62f,0.34f), strokeWidth=strokeT)
                    drawLine(color, O(0.62f,0.34f), O(0.74f,0.34f), strokeWidth=strokeT)
                    listOf(0.46f, 0.56f, 0.66f).forEach { dy ->
                        drawLine(color, O(0.34f,dy), O(0.66f,dy), strokeWidth=strokeT)
                    }
                }
                EdithGlyph.STORE -> {
                    drawPath(Path().apply {
                        moveTo(ox+s*0.26f,oy+s*0.38f); lineTo(ox+s*0.74f,oy+s*0.38f)
                        lineTo(ox+s*0.68f,oy+s*0.78f); lineTo(ox+s*0.32f,oy+s*0.78f); close()
                    }, color, style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.38f,0.20f), Size(s*0.24f,s*0.30f), style=Stroke(strokeW))
                }
                EdithGlyph.CLOUD -> {
                    drawArc(color, 180f, 180f, false, O(0.30f,0.34f), Size(s*0.40f,s*0.30f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.18f,0.46f), Size(s*0.26f,s*0.20f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.56f,0.44f), Size(s*0.26f,s*0.22f), style=Stroke(strokeW))
                    drawLine(color, O(0.20f,0.66f), O(0.80f,0.66f), strokeWidth=strokeW)
                }
                EdithGlyph.GAME -> {
                    drawRoundRect(color, O(0.16f,0.36f), Size(s*0.68f,s*0.30f), cornerRadius=CornerRadius(s*0.14f), style=Stroke(strokeW))
                    drawLine(color, O(0.30f,0.44f), O(0.30f,0.58f), strokeWidth=strokeW)
                    drawLine(color, O(0.23f,0.51f), O(0.37f,0.51f), strokeWidth=strokeW)
                    drawCircle(color, s*0.045f, center=O(0.63f,0.46f))
                    drawCircle(color, s*0.045f, center=O(0.71f,0.55f))
                }
                EdithGlyph.SOCIAL -> {
                    drawCircle(color, s*0.11f, center=O(0.38f,0.38f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.20f,0.52f), Size(s*0.36f,s*0.24f), style=Stroke(strokeW))
                    drawCircle(color, s*0.09f, center=O(0.66f,0.34f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.52f,0.46f), Size(s*0.30f,s*0.20f), style=Stroke(strokeW))
                }
                EdithGlyph.BANK -> {
                    drawPath(Path().apply {
                        moveTo(ox+s*0.50f,oy+s*0.20f); lineTo(ox+s*0.76f,oy+s*0.38f)
                        lineTo(ox+s*0.24f,oy+s*0.38f); close()
                    }, color, style=Stroke(strokeW))
                    listOf(0.34f, 0.50f, 0.66f).forEach { dx ->
                        drawLine(color, O(dx,0.44f), O(dx,0.66f), strokeWidth=strokeW)
                    }
                    drawLine(color, O(0.24f,0.72f), O(0.76f,0.72f), strokeWidth=strokeW)
                }
                EdithGlyph.TOOL -> {
                    drawLine(color, O(0.28f,0.28f), O(0.60f,0.60f), strokeWidth=strokeW)
                    drawCircle(color, s*0.10f, center=O(0.68f,0.68f), style=Stroke(strokeW))
                    drawLine(color, O(0.72f,0.28f), O(0.44f,0.56f), strokeWidth=strokeW)
                    drawRect(color, O(0.30f,0.62f), Size(s*0.12f,s*0.12f), style=Stroke(strokeW))
                }
                EdithGlyph.SFR -> {
                    drawPath(Path().apply {
                        moveTo(ox+s*0.50f,oy+s*0.22f); lineTo(ox+s*0.78f,oy+s*0.50f)
                        lineTo(ox+s*0.50f,oy+s*0.78f); lineTo(ox+s*0.22f,oy+s*0.50f); close()
                    }, color, style=Stroke(strokeW))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.50f,oy+s*0.38f); lineTo(ox+s*0.62f,oy+s*0.50f)
                        lineTo(ox+s*0.50f,oy+s*0.62f); lineTo(ox+s*0.38f,oy+s*0.50f); close()
                    }, color)
                }
                EdithGlyph.FOLDER -> {
                    drawPath(Path().apply {
                        moveTo(ox+s*0.20f,oy+s*0.34f); lineTo(ox+s*0.42f,oy+s*0.34f)
                        lineTo(ox+s*0.48f,oy+s*0.42f); lineTo(ox+s*0.80f,oy+s*0.42f)
                        lineTo(ox+s*0.80f,oy+s*0.72f); lineTo(ox+s*0.20f,oy+s*0.72f); close()
                    }, color, style=Stroke(strokeW))
                    drawLine(color, O(0.20f,0.50f), O(0.80f,0.50f), strokeWidth=strokeT)
                }
                EdithGlyph.SEARCH -> {
                    drawCircle(color, s*0.22f, center=O(0.42f,0.42f), style=Stroke(strokeW))
                    drawLine(color, O(0.58f,0.58f), O(0.78f,0.78f), strokeWidth=strokeW)
                }
                // ---- v38 : les 12 derniers glyphes (géométrie validée en maquette PIL) ----
                EdithGlyph.MICROSOFT -> {
                    // 4 carrés aux couleurs Microsoft, celui en haut à gauche plein
                    val sq = 0.325f; val gp = 0.0667f; val c0 = 0.142f; val c1 = c0 + sq + gp
                    drawRect(Color(0xFFF25022), O(c0,c0), Size(s*sq,s*sq))
                    drawRect(Color(0xFF7FBA00), O(c1,c0), Size(s*sq,s*sq), style=Stroke(strokeW))
                    drawRect(Color(0xFF00A4EF), O(c0,c1), Size(s*sq,s*sq), style=Stroke(strokeW))
                    drawRect(Color(0xFFFFB900), O(c1,c1), Size(s*sq,s*sq), style=Stroke(strokeW))
                }
                EdithGlyph.SAMSUNG -> {
                    // ellipse inclinée + S stylisé (deux arcs)
                    val el = Path()
                    for (i in 0..48) {
                        val a = Math.toRadians(i * 360.0 / 48 - 15.0)
                        val px = cx + s*0.46f * kotlin.math.cos(a).toFloat()
                        val py = cy + s*0.235f * kotlin.math.sin(a).toFloat()
                        if (i == 0) el.moveTo(px, py) else el.lineTo(px, py)
                    }
                    el.close()
                    drawPath(el, color, style=Stroke(strokeW))
                    drawArc(color, 90f, 180f, false, O(0.36f,0.20f), Size(s*0.28f,s*0.26f), style=Stroke(strokeW))
                    drawArc(color, 270f, 180f, false, O(0.36f,0.54f), Size(s*0.28f,s*0.26f), style=Stroke(strokeW))
                }
                EdithGlyph.AQUATEMP -> {
                    // thermomètre + deux vagues
                    drawRoundRect(color, O(0.38f,0.04f), Size(s*0.24f,s*0.58f), cornerRadius = CornerRadius(s*0.12f), style=Stroke(strokeW))
                    drawCircle(color, s*0.17f, center=O(0.5f,0.78f), style=Stroke(strokeW))
                    drawLine(color, O(0.5f,0.28f), O(0.5f,0.66f), strokeWidth=strokeW*1.4f)
                    drawCircle(color, s*0.085f, center=O(0.5f,0.78f))
                    for (k in 0..1) {
                        val wv = Path()
                        for (i in 0..24) {
                            val t = i / 24f
                            val wx = 0.10f + t*0.80f
                            val wy = 0.89f + k*0.06f + 0.03f*kotlin.math.sin(t*3f*Math.PI.toFloat() + k*1.2f)
                            if (i == 0) wv.moveTo(ox+s*wx, oy+s*wy) else wv.lineTo(ox+s*wx, oy+s*wy)
                        }
                        drawPath(wv, color.copy(alpha = .75f), style=Stroke(strokeT))
                    }
                }
                EdithGlyph.ARDOODLE -> {
                    // stylo diagonal + gribouillage + étincelles
                    drawLine(color, O(0.16f,0.82f), O(0.80f,0.12f), strokeWidth=strokeW)
                    drawPath(Path().apply {
                        moveTo(ox+s*0.16f,oy+s*0.82f); lineTo(ox+s*0.26f,oy+s*0.62f); lineTo(ox+s*0.36f,oy+s*0.72f); close()
                    }, color.copy(alpha = .65f), style=Stroke(strokeT))
                    val scr = Path()
                    for (i in 0..32) {
                        val t = i / 32f
                        val sx = 0.06f + t*0.84f
                        val sy = 0.90f + 0.05f*kotlin.math.sin(t*4f*Math.PI.toFloat())
                        if (i == 0) scr.moveTo(ox+s*sx, oy+s*sy) else scr.lineTo(ox+s*sx, oy+s*sy)
                    }
                    drawPath(scr, color.copy(alpha = .8f), style=Stroke(strokeT))
                    listOf(floatArrayOf(0.87f,0.13f,0.08f,0.95f), floatArrayOf(0.66f,0.10f,0.05f,0.70f)).forEach { sp ->
                        for (a in listOf(0f, 45f, 90f, 135f)) {
                            val ar = Math.toRadians(a.toDouble())
                            val ca = kotlin.math.cos(ar).toFloat(); val sn = kotlin.math.sin(ar).toFloat()
                            drawLine(color.copy(alpha = sp[3]),
                                Offset(ox+s*(sp[0]-sp[2]*ca), oy+s*(sp[1]-sp[2]*sn)),
                                Offset(ox+s*(sp[0]+sp[2]*ca), oy+s*(sp[1]+sp[2]*sn)),
                                strokeWidth=strokeT)
                        }
                    }
                }
                EdithGlyph.ENKI -> {
                    // crochets </> stylisés
                    drawPath(Path().apply {
                        moveTo(ox+s*0.325f,oy+s*0.25f); lineTo(ox+s*0.083f,oy+s*0.5f); lineTo(ox+s*0.325f,oy+s*0.75f)
                    }, color, style=Stroke(strokeW, cap=StrokeCap.Round, join=StrokeJoin.Round))
                    drawLine(color, O(0.467f,0.104f), O(0.533f,0.896f), strokeWidth=s*0.05f)
                    drawPath(Path().apply {
                        moveTo(ox+s*0.675f,oy+s*0.25f); lineTo(ox+s*0.917f,oy+s*0.5f); lineTo(ox+s*0.675f,oy+s*0.75f)
                    }, color, style=Stroke(strokeW, cap=StrokeCap.Round, join=StrokeJoin.Round))
                }
                EdithGlyph.FATSECRET -> {
                    // pomme : corps, deux lobes, queue, feuille
                    drawArc(color, 300f, 300f, false, O(0.17f,0.28f), Size(s*0.66f,s*0.62f), style=Stroke(strokeW))
                    drawArc(color, 170f, 150f, false, O(0.25f,0.16f), Size(s*0.22f,s*0.18f), style=Stroke(strokeW))
                    drawArc(color, 220f, 150f, false, O(0.53f,0.16f), Size(s*0.22f,s*0.18f), style=Stroke(strokeW))
                    drawLine(color, O(0.5f,0.26f), O(0.55f,0.10f), strokeWidth=strokeT)
                    drawOval(color, O(0.58f,0.03f), Size(s*0.22f,s*0.10f), style=Stroke(strokeT))
                }
                EdithGlyph.HEARING -> {
                    // oreille + ondes
                    val ear = Path()
                    for (i in 0..40) {
                        val t = i / 40f
                        val ex = 0.55f + (-55f + 50f*kotlin.math.sin(t*2.6f)) * 1.15f/240f
                        val ey = 0.5f + (-70f + 95f*t - 38f*kotlin.math.sin(t*3.4f)) * 1.15f/240f
                        if (i == 0) ear.moveTo(ox+s*ex, oy+s*ey) else ear.lineTo(ox+s*ex, oy+s*ey)
                    }
                    drawPath(ear, color, style=Stroke(strokeW, cap=StrokeCap.Round))
                    drawCircle(color, s*0.067f, center=O(0.481f,0.605f), style=Stroke(strokeT))
                    for (k in 0..2) {
                        val r = 0.17f + k*0.09f
                        drawArc(color.copy(alpha = .9f - k*.15f), -52f, 104f, false,
                            O(0.65f-r, 0.36f-r), Size(s*2f*r, s*2f*r), style=Stroke(strokeW - k*strokeT*0.3f))
                    }
                }
                EdithGlyph.AVOCAT -> {
                    // balance de justice
                    drawLine(color, O(0.5f,0.10f), O(0.5f,0.86f), strokeWidth=strokeW)
                    drawLine(color, O(0.13f,0.10f), O(0.87f,0.10f), strokeWidth=strokeW)
                    drawLine(color, O(0.28f,0.86f), O(0.72f,0.86f), strokeWidth=strokeW)
                    drawLine(color, O(0.13f,0.10f), O(0.015f,0.36f), strokeWidth=strokeT)
                    drawLine(color, O(0.13f,0.10f), O(0.245f,0.36f), strokeWidth=strokeT)
                    drawLine(color, O(0.87f,0.10f), O(0.755f,0.36f), strokeWidth=strokeT)
                    drawLine(color, O(0.87f,0.10f), O(0.985f,0.36f), strokeWidth=strokeT)
                    drawArc(color, 0f, 180f, false, O(0.015f,0.36f), Size(s*0.23f,s*0.17f), style=Stroke(strokeW))
                    drawArc(color, 0f, 180f, false, O(0.755f,0.36f), Size(s*0.23f,s*0.17f), style=Stroke(strokeW))
                }
                EdithGlyph.LOVESPOUSE -> {
                    // cœur + ligne de pouls
                    drawPath(Path().apply {
                        moveTo(ox+s*0.5f, oy+s*0.74f)
                        cubicTo(ox+s*0.10f,oy+s*0.46f, ox+s*0.18f,oy+s*0.08f, ox+s*0.5f,oy+s*0.26f)
                        cubicTo(ox+s*0.82f,oy+s*0.08f, ox+s*0.90f,oy+s*0.46f, ox+s*0.5f,oy+s*0.74f)
                        close()
                    }, color, style=Stroke(strokeW, join=StrokeJoin.Round))
                    drawPath(Path().apply {
                        moveTo(ox+s*0.14f,oy+s*0.88f); lineTo(ox+s*0.34f,oy+s*0.88f); lineTo(ox+s*0.42f,oy+s*0.78f)
                        lineTo(ox+s*0.52f,oy+s*0.95f); lineTo(ox+s*0.60f,oy+s*0.88f); lineTo(ox+s*0.86f,oy+s*0.88f)
                    }, color, style=Stroke(strokeW, cap=StrokeCap.Round, join=StrokeJoin.Round))
                }
                EdithGlyph.LOTUS -> {
                    // lotus : pétale central + deux pétales latéraux + bol
                    val pet = Path()
                    for (i in 0..24) {
                        val u = 2f*(i / 24f) - 1f
                        val px = 0.5f + 0.14f*u*u*u
                        val py = 0.164f + 0.336f*u*u
                        if (i == 0) pet.moveTo(ox+s*px, oy+s*py) else pet.lineTo(ox+s*px, oy+s*py)
                    }
                    drawPath(pet, color, style=Stroke(strokeW, cap=StrokeCap.Round))
                    for (sgn in listOf(-1f, 1f)) {
                        val side = Path()
                        for (i in 0..22) {
                            val t = (i / 22f) * 0.88f
                            val sx = 0.5f + sgn*(0.106f + 0.407f*t)
                            val sy = 0.695f - 0.372f*kotlin.math.sin(Math.PI.toFloat()*kotlin.math.min(1.15f*t, 1f))
                            if (i == 0) side.moveTo(ox+s*sx, oy+s*sy) else side.lineTo(ox+s*sx, oy+s*sy)
                        }
                        drawPath(side, color, style=Stroke(strokeW, cap=StrokeCap.Round))
                    }
                    drawArc(color, 0f, 180f, false, O(0.057f,0.599f), Size(s*0.886f,s*0.241f), style=Stroke(strokeW))
                }
                EdithGlyph.REMOTE -> {
                    // télécommande + arcs de signal
                    drawRoundRect(color, O(0.30f,0.10f), Size(s*0.40f,s*0.80f), cornerRadius = CornerRadius(s*0.10f), style=Stroke(strokeW))
                    drawCircle(color, s*0.085f, center=O(0.5f,0.24f), style=Stroke(strokeW))
                    for (br in 0..1) for (bc in 0..2)
                        drawCircle(color, s*0.028f, center=O(0.39f + bc*0.11f, 0.46f + br*0.12f))
                    for (k in 0..1) {
                        val rr = 0.10f + k*0.07f
                        drawArc(color.copy(alpha = .85f - k*.25f), -60f, 120f, false,
                            O(0.78f-rr, 0.16f-rr), Size(s*2f*rr, s*2f*rr), style=Stroke(strokeT))
                    }
                }
                EdithGlyph.SHOPPING -> {
                    // sac shopping + anse + flèche livraison (Wyyide)
                    drawRoundRect(color, O(0.167f,0.271f), Size(s*0.666f,s*0.667f), cornerRadius = CornerRadius(s*0.075f), style=Stroke(strokeW))
                    drawArc(color, 180f, 180f, false, O(0.3125f,0.021f), Size(s*0.375f,s*0.375f), style=Stroke(strokeW))
                    drawLine(color, O(0.358f,0.604f), O(0.567f,0.604f), strokeWidth=strokeW)
                    drawPath(Path().apply {
                        moveTo(ox+s*0.508f,oy+s*0.533f); lineTo(ox+s*0.625f,oy+s*0.604f); lineTo(ox+s*0.508f,oy+s*0.675f)
                    }, color, style=Stroke(strokeT, cap=StrokeCap.Round, join=StrokeJoin.Round))
                }
                EdithGlyph.APPS_GRID -> {
                    for (r in 0..2) for (c in 0..2)
                        drawRect(color, O(0.26f+c*0.22f, 0.26f+r*0.22f), Size(s*0.12f,s*0.12f), style=Stroke(strokeW))
                }
            }
        }
    }
}

@Composable
fun EdithAppButton(
    app: EdithApp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    showLabel: Boolean = false
) {
    val y = LocalYanis.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.clickable(onClick = onClick)) {
        EdithIcon(glyph = glyphFor(app), modifier = Modifier.size(size), accent = accentFor(app))
        if (showLabel) {
            Spacer(Modifier.height(2.dp))
            BasicText(app.label.uppercase(),
                style = TextStyle(color = y.ink, fontSize = 7.sp, fontFamily = FontFamily.Monospace),
                maxLines = 1
            )
        }
    }
}
