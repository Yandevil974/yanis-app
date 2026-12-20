package com.yanis.arc.watch

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Générateur embarqué des deux vrais paquets Tizen `.wgt` (360×360 rond) pour Samsung Gear S3 (v64) :
 *
 * 1. `yanis-watchface.wgt` (`YanisWF001.YanisClock`) :
 *    Vrai cadran horloger Tizen (`wearable_clock`) style Iron Man Or/Ambre + Arc Reactor Bleu-Cyan,
 *    date française, batterie montre, mode Always-On (Ambient) et appui central ouvrant l'app YANIS.
 *
 * 2. `yanis-watch-app.wgt` (`YanisApp01.YanisWatch`) :
 *    Vraie application montre Tizen 360×360 pilotable à la lunette rotative crantée (`rotarydetent`),
 *    dictée vocale / clavier natif Tizen et liaison directe HTTP JSON avec `GearLocalServer` du Z Fold 5.
 */
object GearWgtPackages {

    fun buildWatchFaceFiles(): List<GearWgtSigner.WgtFile> {
        val iconPng = renderReactorIconPng(isWatchFace = true)
        val configXml = """<?xml version="1.0" encoding="UTF-8"?>
<widget xmlns="http://www.w3.org/ns/widgets" xmlns:tizen="http://tizen.org/ns/widgets" id="http://yanis.arc/watchface" version="1.0.0" viewmodes="maximized">
    <tizen:application id="YanisWF001.YanisClock" package="YanisWF001" required_version="2.3.2" ambient_support="enable"/>
    <author email="yanis@zfold5.local">YANIS</author>
    <content src="index.html"/>
    <feature name="http://tizen.org/feature/screen.size.all"/>
    <feature name="http://tizen.org/feature/screen.shape.circle"/>
    <icon src="icon.png"/>
    <name>YANIS Cadran</name>
    <tizen:category name="http://tizen.org/category/wearable_clock"/>
    <tizen:privilege name="http://tizen.org/privilege/application.launch"/>
    <tizen:privilege name="http://tizen.org/privilege/alarm"/>
    <tizen:profile name="wearable"/>
    <tizen:setting background-support="disable" encryption="disable" hwkey-event="enable"/>
</widget>
"""
        val html = renderWatchFaceHtml()
        return listOf(
            GearWgtSigner.WgtFile("config.xml", configXml.toByteArray(Charsets.UTF_8)),
            GearWgtSigner.WgtFile("icon.png", iconPng),
            GearWgtSigner.WgtFile("index.html", html.toByteArray(Charsets.UTF_8))
        )
    }

    fun renderWatchFaceHtml(): String = WATCHFACE_HTML

    fun buildWatchAppFiles(ctx: Context): List<GearWgtSigner.WgtFile> {
        val iconPng = renderReactorIconPng(isWatchFace = false)
        val configXml = """<?xml version="1.0" encoding="UTF-8"?>
<widget xmlns="http://www.w3.org/ns/widgets" xmlns:tizen="http://tizen.org/ns/widgets" id="http://yanis.arc/watchapp" version="1.0.0" viewmodes="maximized">
    <access origin="*" subdomains="true"/>
    <tizen:application id="YanisApp01.YanisWatch" package="YanisApp01" required_version="2.3.2"/>
    <author email="yanis@zfold5.local">YANIS</author>
    <content src="index.html"/>
    <feature name="http://tizen.org/feature/screen.size.all"/>
    <feature name="http://tizen.org/feature/screen.shape.circle"/>
    <icon src="icon.png"/>
    <name>YANIS</name>
    <tizen:privilege name="http://tizen.org/privilege/internet"/>
    <tizen:profile name="wearable"/>
    <tizen:setting background-support="disable" encryption="disable" hwkey-event="enable"/>
</widget>
"""
        val html = renderWatchAppHtml(ctx)

        return listOf(
            GearWgtSigner.WgtFile("config.xml", configXml.toByteArray(Charsets.UTF_8)),
            GearWgtSigner.WgtFile("icon.png", iconPng),
            GearWgtSigner.WgtFile("index.html", html.toByteArray(Charsets.UTF_8))
        )
    }

    fun renderWatchAppHtml(ctx: Context): String {
        val defaultIp = GearWatchPrefs.localIpv4Addresses().firstOrNull().orEmpty()
        val port = GearWatchPrefs.serverPort(ctx)
        val token = GearWatchPrefs.watchToken(ctx)
        return WATCH_APP_HTML_TEMPLATE
            .replace("__DEFAULT_FOLD_IP__", escapeJs(defaultIp))
            .replace("__DEFAULT_PORT__", port.toString())
            .replace("__PAIR_TOKEN__", escapeJs(token))
    }

    /**
     * v79 — Vrai Hologramme 3D animé YANIS 360×360 pour la Samsung Gear S3 :
     * affiche l'hologramme réel (`edith_model` via `/holo.png`) avec balancement 3D,
     * anneaux orbitaux Or/Cyan, réticule réacteur thoracique, faisceau de scan holographique,
     * particules flottantes, heure en direct et pilotage vocal/lunette crantée.
     */
    fun renderWatchHologramHtml(ctx: Context, startInCommandMode: Boolean = false): String {
        val defaultIp = GearWatchPrefs.localIpv4Addresses().firstOrNull().orEmpty()
        val port = GearWatchPrefs.serverPort(ctx)
        val token = GearWatchPrefs.watchToken(ctx)
        return WATCH_HOLOGRAM_HTML_TEMPLATE
            .replace("__DEFAULT_FOLD_IP__", escapeJs(defaultIp))
            .replace("__DEFAULT_PORT__", port.toString())
            .replace("__PAIR_TOKEN__", escapeJs(token))
            .replace("__START_CMD__", if (startInCommandMode) "true" else "false")
    }

    /**
     * Génère le cadran haute résolution 720×720 (2× l'écran AMOLED 360×360 de la Gear S3)
     * compatible immédiatement avec le cadran préinstallé Samsung « Photo+ » (Ma photo+)
     * dans Galaxy Wearable — zéro certificat requis, affichage permanent au poignet.
     */
    fun renderPhotoWatchFacePng(): ByteArray {
        val size = 720
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f

        // 1. Fond obsidienne profond
        c.drawColor(Color.parseColor("#03060B"))

        // 2. Halo radial ambiant sous le coeur Arc Reactor (moitié inférieure pour laisser
        //    l'heure numérique native Tizen parfaitement lisible dans la moitié supérieure)
        val coreY = 452f
        val ambientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, coreY, 240f,
                intArrayOf(
                    Color.parseColor("#5535D6FF"),
                    Color.parseColor("#2212405A"),
                    Color.parseColor("#0003060B")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(cx, coreY, 240f, ambientPaint)

        // 3. Couronne télémétrique extérieure Or/Ambre + Cramoisi Iron Man
        val outerCrimson = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#A52622")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        c.drawCircle(cx, cy, 350f, outerCrimson)

        val outerGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5B841")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawCircle(cx, cy, 340f, outerGold)

        // 4. 60 graduations minutes + 12 index horaires Or Stark sur 360°
        val tickMinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#667CEEFF")
            strokeWidth = 2.5f
            strokeCap = Paint.Cap.ROUND
        }
        val tickHourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5B841")
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 60) {
            val rad = (i * 6.0 - 90.0) * PI / 180.0
            val isHour = (i % 5 == 0)
            val rOuter = 332f
            val rInner = if (isHour) 304f else 320f
            c.drawLine(
                cx + (rInner * cos(rad)).toFloat(),
                cy + (rInner * sin(rad)).toFloat(),
                cx + (rOuter * cos(rad)).toFloat(),
                cy + (rOuter * sin(rad)).toFloat(),
                if (isHour) tickHourPaint else tickMinPaint
            )
        }

        // 5. Cadre HUD supérieur dédié à l'heure native Tizen (« Photo+ » place l'heure en haut)
        val hudFrameRect = RectF(150f, 118f, 570f, 290f)
        val hudFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#AA06101C")
            style = Paint.Style.FILL
        }
        val hudStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8835D6FF")
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        c.drawRoundRect(hudFrameRect, 22f, 22f, hudFill)
        c.drawRoundRect(hudFrameRect, 22f, 22f, hudStroke)

        val topTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5B841")
            textSize = 20f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.22f
        }
        c.drawText("YANIS · CHRONO HUD", cx, 102f, topTagPaint)

        // 6. Coeur Arc Reactor Bleu-Cyan + couronne segmentée Or/Ambre (bas-centre)
        val coilGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5B841")
            style = Paint.Style.STROKE
            strokeWidth = 9f
        }
        c.drawCircle(cx, coreY, 108f, coilGold)

        val coilCrimson = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C9382E")
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        c.drawCircle(cx, coreY, 94f, coilCrimson)

        val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#35D6FF")
            style = Paint.Style.STROKE
            strokeWidth = 12f
            strokeCap = Paint.Cap.BUTT
        }
        val segRect = RectF(cx - 78f, coreY - 78f, cx + 78f, coreY + 78f)
        for (k in 0 until 10) {
            c.drawArc(segRect, k * 36f + 4f, 24f, false, segmentPaint)
        }

        val coreGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, coreY, 58f,
                intArrayOf(
                    Color.parseColor("#FFFFFFFF"),
                    Color.parseColor("#EE7CEEFF"),
                    Color.parseColor("#CC1998CC"),
                    Color.parseColor("#00050B14")
                ),
                floatArrayOf(0f, 0.42f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(cx, coreY, 58f, coreGlow)

        val innerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6FBFF")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawCircle(cx, coreY, 42f, innerRing)

        // 7. Signature YANIS en bas du cadran
        val bottomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9CEEFF")
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.28f
        }
        c.drawText("YANIS", cx, 610f, bottomPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CC9E47")
            textSize = 15f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.18f
        }
        c.drawText("ARC REACTOR · Z FOLD 5", cx, 636f, subPaint)

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    fun savePhotoWatchFaceToGallery(ctx: Context, pngBytes: ByteArray): Result<String> = runCatching {
        val resolver = ctx.contentResolver
        val fileName = "Cadran_YANIS_GearS3.png"
        // Supprime un éventuel exemplaire précédent du même nom dans Pictures/YANIS pour éviter les doublons
        runCatching {
            resolver.delete(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                "${MediaStore.Images.Media.DISPLAY_NAME} = ? AND ${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                arrayOf(fileName, "%YANIS%")
            )
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/YANIS")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Impossible d'écrire dans la Galerie Android (MediaStore).")
        resolver.openOutputStream(uri)?.use { it.write(pngBytes) }
            ?: error("Flux d'écriture Galerie indisponible.")
        val done = ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }
        resolver.update(uri, done, null, null)
        "Galerie Android → Album « YANIS » ($fileName)"
    }

    private fun escapeJs(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("'", "\\'")

    private fun renderReactorIconPng(isWatchFace: Boolean): ByteArray {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#050B14")
            style = Paint.Style.FILL
        }
        c.drawCircle(cx, cy, 60f, bgPaint)

        // Couronne extérieure Or Iron Man
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(if (isWatchFace) "#F5B841" else "#FF9A2E")
            style = Paint.Style.STROKE
            strokeWidth = 7f
        }
        c.drawCircle(cx, cy, 55f, goldPaint)

        // Anneau intermédiaire cramoisi / ambre
        val crimsonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B52B27")
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        c.drawCircle(cx, cy, 45f, crimsonPaint)

        // Halo Arc Reactor Bleu-Cyan
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, 38f,
                intArrayOf(
                    Color.parseColor("#EE9CF2FF"),
                    Color.parseColor("#CC35D6FF"),
                    Color.parseColor("#00050B14")
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(cx, cy, 38f, glowPaint)

        val cyanRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7CEEFF")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawCircle(cx, cy, 26f, cyanRing)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (isWatchFace) 19f else 22f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        c.drawText(if (isWatchFace) "12:00" else "Y", cx, cy + 7f, textPaint)

        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        bmp.recycle()
        return bos.toByteArray()
    }

    private const val WATCHFACE_HTML = """<!DOCTYPE html>
<html lang="fr">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=360, height=360, user-scalable=no"/>
<title>YANIS Cadran</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; -webkit-user-select: none; }
  html, body {
    width: 360px; height: 360px; overflow: hidden;
    background: #030710; color: #EAFBFF;
    font-family: sans-serif;
  }
  #dial { position: relative; width: 360px; height: 360px; border-radius: 50%; }
  canvas { position: absolute; left: 0; top: 0; width: 360px; height: 360px; }
  #hud {
    position: absolute; inset: 0;
    display: flex; flex-direction: column;
    align-items: center; justify-content: center;
    pointer-events: none;
  }
  #brand {
    font-size: 13px; letter-spacing: 4px; font-weight: 700;
    color: #F5B841; margin-bottom: 6px;
    text-shadow: 0 0 8px rgba(245,184,65,0.55);
  }
  #time {
    font-size: 64px; font-weight: 800; letter-spacing: 2px; line-height: 1;
    color: #F4FDFF;
    text-shadow: 0 0 18px rgba(53,214,255,0.75);
  }
  #date {
    margin-top: 8px; font-size: 15px; font-weight: 600; letter-spacing: 2px;
    color: #7CEEFF;
  }
  #sub {
    margin-top: 16px; display: flex; gap: 14px; align-items: center;
    font-size: 13px; color: #FFBA52; font-weight: 700;
  }
  #tapZone {
    position: absolute; left: 105px; top: 105px; width: 150px; height: 150px;
    border-radius: 50%; pointer-events: auto;
  }
  body.ambient #brand, body.ambient #sub { opacity: 0.35; }
  body.ambient #time { text-shadow: none; color: #7CEEFF; font-weight: 400; }
</style>
</head>
<body>
<div id="dial">
  <canvas id="ring" width="360" height="360"></canvas>
  <div id="hud">
    <div id="brand">YANIS · ARC</div>
    <div id="time">00:00</div>
    <div id="date">---</div>
    <div id="sub"><span id="bat">⚡ --%</span><span>•</span><span id="sec">:00</span></div>
  </div>
  <div id="tapZone"></div>
</div>
<script>
(function() {
  var cv = document.getElementById('ring');
  var ctx = cv.getContext('2d');
  var elTime = document.getElementById('time');
  var elDate = document.getElementById('date');
  var elBat = document.getElementById('bat');
  var elSec = document.getElementById('sec');
  var ambient = false;
  var batteryPct = null;
  var DAYS = ['DIM','LUN','MAR','MER','JEU','VEN','SAM'];
  var MONTHS = ['JAN','FEV','MAR','AVR','MAI','JUN','JUL','AOU','SEP','OCT','NOV','DEC'];

  function pad(n) { return n < 10 ? '0' + n : '' + n; }

  function updateBattery() {
    try {
      if (navigator.getBattery) {
        navigator.getBattery().then(function(b) {
          batteryPct = Math.round(b.level * 100);
          b.addEventListener('levelchange', function() {
            batteryPct = Math.round(b.level * 100);
          });
        });
      } else if (window.tizen && tizen.systeminfo) {
        tizen.systeminfo.getPropertyValue('BATTERY', function(b) {
          batteryPct = Math.round(b.level * 100);
        });
      }
    } catch (e) {}
  }

  function drawRing(now) {
    ctx.clearRect(0, 0, 360, 360);
    var cx = 180, cy = 180;
    var s = now.getSeconds();

    if (!ambient) {
      var g = ctx.createRadialGradient(cx, cy, 24, cx, cy, 175);
      g.addColorStop(0, 'rgba(53,214,255,0.22)');
      g.addColorStop(0.55, 'rgba(12,32,58,0.16)');
      g.addColorStop(1, 'rgba(3,7,16,0.98)');
      ctx.fillStyle = g;
      ctx.beginPath(); ctx.arc(cx, cy, 178, 0, Math.PI * 2); ctx.fill();
    }

    // Couronne Or Iron Man 60 graduations
    for (var i = 0; i < 60; i++) {
      var ang = (i * 6 - 90) * Math.PI / 180;
      var major = (i % 5 === 0);
      var r1 = major ? 156 : 163;
      var r2 = 172;
      ctx.strokeStyle = ambient
        ? (major ? '#4E7D88' : '#1C2E36')
        : (i <= s ? '#35D6FF' : (major ? '#F5B841' : 'rgba(245,184,65,0.32)'));
      ctx.lineWidth = major ? 3.2 : 1.5;
      ctx.beginPath();
      ctx.moveTo(cx + Math.cos(ang) * r1, cy + Math.sin(ang) * r1);
      ctx.lineTo(cx + Math.cos(ang) * r2, cy + Math.sin(ang) * r2);
      ctx.stroke();
    }

    if (!ambient) {
      // Anneau ambre/or extérieur + anneau cyan Arc Reactor intérieur
      ctx.strokeStyle = 'rgba(245,184,65,0.65)';
      ctx.lineWidth = 2.2;
      ctx.beginPath(); ctx.arc(cx, cy, 148, 0, Math.PI * 2); ctx.stroke();

      ctx.strokeStyle = 'rgba(181,43,39,0.55)';
      ctx.lineWidth = 2;
      ctx.beginPath(); ctx.arc(cx, cy, 141, 0, Math.PI * 2); ctx.stroke();

      var endAng = ((s / 60) * 360 - 90) * Math.PI / 180;
      ctx.strokeStyle = '#35D6FF';
      ctx.lineWidth = 4;
      ctx.beginPath();
      ctx.arc(cx, cy, 132, -Math.PI / 2, endAng, false);
      ctx.stroke();
    }
  }

  function render() {
    var now = new Date();
    elTime.textContent = pad(now.getHours()) + ':' + pad(now.getMinutes());
    elDate.textContent = DAYS[now.getDay()] + ' ' + pad(now.getDate()) + ' ' + MONTHS[now.getMonth()];
    elSec.textContent = ambient ? 'AOD' : (':' + pad(now.getSeconds()));
    elBat.textContent = batteryPct !== null ? ('⚡ ' + batteryPct + '%') : '⚡ OK';
    drawRing(now);
  }

  document.getElementById('tapZone').addEventListener('click', function() {
    try {
      if (window.location && window.location.protocol.indexOf('http') === 0) {
        window.location.href = '/app' + (window.location.search || '');
      } else if (window.tizen && tizen.application) {
        tizen.application.launch('YanisApp01.YanisWatch');
      }
    } catch (e) {}
  });

  window.addEventListener('ambientmodechanged', function(ev) {
    ambient = !!(ev && ev.detail && ev.detail.ambientMode);
    document.body.className = ambient ? 'ambient' : '';
    render();
  });
  window.addEventListener('timetick', render);
  document.addEventListener('visibilitychange', function() { if (!document.hidden) render(); });

  updateBattery();
  render();
  setInterval(function() { if (!ambient) render(); }, 1000);
})();
</script>
</body>
</html>
"""

    private const val WATCH_APP_HTML_TEMPLATE = """<!DOCTYPE html>
<html lang="fr">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=360, height=360, user-scalable=no"/>
<title>YANIS</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body {
    width: 360px; height: 360px; overflow: hidden;
    background: radial-gradient(circle at 50% 44%, #0B2239 0%, #050B14 68%, #02050A 100%);
    color: #ECFCFF; font-family: sans-serif;
  }
  #wheel {
    position: relative; width: 360px; height: 360px; border-radius: 50%;
    border: 3px solid rgba(245,184,65,0.65);
    display: flex; flex-direction: column; align-items: center; justify-content: space-between;
    padding: 22px 28px 24px 28px;
  }
  #topBar {
    text-align: center; font-size: 12px; font-weight: 700; letter-spacing: 1.5px;
    color: #F5B841;
  }
  #dot { display: inline-block; width: 8px; height: 8px; border-radius: 50%; background: #FF9800; margin-right: 5px; }
  #dot.ok { background: #35FF9A; box-shadow: 0 0 8px #35FF9A; }
  #orb {
    width: 118px; height: 118px; border-radius: 50%;
    border: 3.5px solid #F5B841;
    box-shadow: 0 0 22px rgba(53,214,255,0.65), inset 0 0 20px rgba(53,214,255,0.55);
    background: radial-gradient(circle, #8CF4FF 0%, #1CA8DB 44%, #082338 82%, #4A1919 100%);
    display: flex; flex-direction: column; align-items: center; justify-content: center;
    text-align: center; padding: 8px;
  }
  #orb:active { transform: scale(0.95); }
  #orbTitle { font-size: 15px; font-weight: 800; color: #FFFFFF; text-shadow: 0 1px 4px #000; }
  #orbHint { font-size: 11px; color: #FFF3D1; margin-top: 3px; font-weight: 600; }
  #replyBox {
    width: 274px; height: 86px; overflow-y: auto;
    background: rgba(6,18,32,0.86);
    border: 1px solid rgba(53,214,255,0.42);
    border-radius: 16px; padding: 8px 12px;
    font-size: 14px; line-height: 1.32; text-align: center; color: #DFF9FF;
  }
  #bezelHint { font-size: 11px; color: #7CEEFF; letter-spacing: 0.6px; }
  #modal {
    display: none; position: absolute; inset: 0; border-radius: 50%;
    background: rgba(3,8,16,0.96);
    flex-direction: column; align-items: center; justify-content: center;
    padding: 36px; gap: 10px;
  }
  #modal.show { display: flex; }
  #modal input {
    width: 250px; height: 42px; border-radius: 21px;
    border: 2px solid #35D6FF; background: #0A1B2E; color: #FFF;
    font-size: 16px; text-align: center; padding: 0 12px;
  }
  .rowBtns { display: flex; gap: 10px; }
  .btn {
    padding: 8px 16px; border-radius: 18px; border: 1.5px solid #F5B841;
    background: #102B44; color: #FFF; font-size: 14px; font-weight: 700;
  }
</style>
</head>
<body>
<div id="wheel">
  <div id="topBar"><span id="dot"></span><span id="statusTxt">YANIS · GEAR S3</span></div>
  <div style="display:flex;align-items:center;justify-content:center;gap:14px;">
    <button class="btn" id="btnPrev" style="padding:8px 11px;border-radius:50%;">◀</button>
    <div id="orb">
      <div id="orbTitle">DICTER / ÉCRIRE</div>
      <div id="orbHint">Tourne la lunette ↻</div>
    </div>
    <button class="btn" id="btnNext" style="padding:8px 11px;border-radius:50%;">▶</button>
  </div>
  <div id="replyBox">Tourne la lunette crantée (ou ◀ ▶) pour choisir une action ou touche le réacteur central.</div>
  <div id="bezelHint">1 / 9 · Lunette rotative active</div>

  <div id="modal">
    <div id="modalTitle" style="font-size:14px;color:#F5B841;font-weight:700;">Parler ou écrire à YANIS</div>
    <input id="txtInput" type="text" placeholder="Touche le micro du clavier…"/>
    <div class="rowBtns">
      <button class="btn" id="btnCancel">Annuler</button>
      <button class="btn" id="btnSend" style="border-color:#35D6FF;background:#0E4968;">Envoyer</button>
    </div>
  </div>
</div>
<script>
(function() {
  var DEFAULT_IP = "__DEFAULT_FOLD_IP__";
  var PORT = __DEFAULT_PORT__;
  var TOKEN = "__PAIR_TOKEN__";

  var ITEMS = [
    { label: "DICTER / ÉCRIRE", sub: "Voix ou clavier", mode: "ask" },
    { label: "ÉTAT FOLD 5", sub: "Batterie & heure", cmd: "batterie et heure" },
    { label: "LAMPE ON", sub: "Allumer torche", cmd: "allume la lampe" },
    { label: "LAMPE OFF", sub: "Éteindre torche", cmd: "éteins la lampe" },
    { label: "MINUTEUR 5M", sub: "Lancer 5 min", cmd: "minuteur 5 minutes" },
    { label: "STOP MINUTEUR", sub: "Arrêter", cmd: "arrête le minuteur" },
    { label: "NOTIFICATIONS", sub: "Lire sur Fold", cmd: "lis mes notifications" },
    { label: "CADRAN 360°", sub: "Mode horloge Arc", mode: "face" },
    { label: "IP DU FOLD", sub: "Configurer Wi-Fi", mode: "ip" }
  ];

  var idx = 0;
  var modalMode = "ask";
  var httpHost = (window.location && window.location.protocol.indexOf("http") === 0 && window.location.hostname) ? window.location.hostname : "";
  var foldIp = httpHost || localStorage.getItem("yanis_fold_ip") || DEFAULT_IP;

  var elDot = document.getElementById("dot");
  var elStatus = document.getElementById("statusTxt");
  var elTitle = document.getElementById("orbTitle");
  var elHint = document.getElementById("orbHint");
  var elReply = document.getElementById("replyBox");
  var elBezel = document.getElementById("bezelHint");
  var elModal = document.getElementById("modal");
  var elModalTitle = document.getElementById("modalTitle");
  var elInput = document.getElementById("txtInput");

  function buzz(ms) { try { if (navigator.vibrate) navigator.vibrate(ms); } catch (e) {} }

  function refreshWheel() {
    var it = ITEMS[idx];
    elTitle.textContent = it.label;
    elHint.textContent = it.sub;
    elBezel.textContent = (idx + 1) + " / " + ITEMS.length + " · Fold " + (foldIp || "non réglé");
  }

  function baseUrl() { return "http://" + foldIp + ":" + PORT; }

  function pingFold() {
    if (!foldIp) {
      elDot.className = "";
      elStatus.textContent = "IP FOLD À RÉGLER";
      return;
    }
    var xhr = new XMLHttpRequest();
    xhr.open("GET", baseUrl() + "/status", true);
    xhr.timeout = 4000;
    xhr.setRequestHeader("X-Yanis-Token", TOKEN);
    xhr.onload = function() {
      if (xhr.status === 200) {
        try {
          var j = JSON.parse(xhr.responseText);
          elDot.className = "ok";
          var batTxt = (typeof j.phoneBattery === "number" && j.phoneBattery >= 0) ? (j.phoneBattery + "%") : "OK";
          elStatus.textContent = "FOLD " + batTxt + (j.lastTime ? (" · " + j.lastTime) : "");
          if (j.lastReply && elReply.dataset.touched !== "1") {
            elReply.textContent = j.lastReply;
          }
        } catch (e) {}
      } else {
        elDot.className = "";
        elStatus.textContent = "JETON REFUSÉ (" + xhr.status + ")";
      }
    };
    xhr.onerror = xhr.ontimeout = function() {
      elDot.className = "";
      elStatus.textContent = "HORS WI-FI (" + foldIp + ")";
    };
    xhr.send();
  }

  function sendCommand(text) {
    if (!foldIp) {
      openModal("ip");
      return;
    }
    elReply.dataset.touched = "1";
    elReply.textContent = "⏳ « " + text + " »…";
    var xhr = new XMLHttpRequest();
    xhr.open("POST", baseUrl() + "/command", true);
    xhr.timeout = 22000;
    xhr.setRequestHeader("Content-Type", "application/json; charset=utf-8");
    xhr.setRequestHeader("X-Yanis-Token", TOKEN);
    xhr.onload = function() {
      try {
        var j = JSON.parse(xhr.responseText);
        if (j.ok) {
          buzz(70);
          elDot.className = "ok";
          elReply.textContent = j.reply || "Exécuté.";
        } else {
          elReply.textContent = "Erreur : " + (j.error || xhr.status);
        }
      } catch (e) {
        elReply.textContent = "Réponse invalide du Fold.";
      }
    };
    xhr.onerror = xhr.ontimeout = function() {
      elDot.className = "";
      elReply.textContent = "Fold injoignable sur " + foldIp + ":" + PORT + ". Vérifie le Wi-Fi / partage de connexion.";
    };
    xhr.send(JSON.stringify({ text: text }));
  }

  function openModal(mode) {
    modalMode = mode;
    if (mode === "ip") {
      elModalTitle.textContent = "IP Wi-Fi du Z Fold 5";
      elInput.placeholder = "ex : 192.168.1.25";
      elInput.value = foldIp || "";
    } else {
      elModalTitle.textContent = "Parler ou écrire à YANIS";
      elInput.placeholder = "Touche le micro du clavier…";
      elInput.value = "";
    }
    elModal.className = "show";
    setTimeout(function() { elInput.focus(); }, 80);
  }

  function closeModal() { elModal.className = ""; elInput.blur(); }

  document.getElementById("orb").addEventListener("click", function() {
    buzz(25);
    var it = ITEMS[idx];
    if (it.mode === "ask") openModal("ask");
    else if (it.mode === "ip") openModal("ip");
    else if (it.mode === "face") {
      if (window.location && window.location.protocol.indexOf("http") === 0) {
        window.location.href = "/cadran" + (window.location.search || ("?token=" + encodeURIComponent(TOKEN)));
      }
    } else if (it.cmd) sendCommand(it.cmd);
  });

  document.getElementById("btnPrev").addEventListener("click", function() {
    idx = (idx - 1 + ITEMS.length) % ITEMS.length;
    buzz(15);
    refreshWheel();
  });
  document.getElementById("btnNext").addEventListener("click", function() {
    idx = (idx + 1) % ITEMS.length;
    buzz(15);
    refreshWheel();
  });

  document.getElementById("btnCancel").addEventListener("click", closeModal);
  document.getElementById("btnSend").addEventListener("click", function() {
    var v = (elInput.value || "").trim();
    closeModal();
    if (!v) return;
    if (modalMode === "ip") {
      foldIp = v.replace(/^https?:\/\//, "").split(":")[0];
      localStorage.setItem("yanis_fold_ip", foldIp);
      refreshWheel();
      pingFold();
    } else {
      sendCommand(v);
    }
  });

  document.addEventListener("rotarydetent", function(ev) {
    if (elModal.className === "show") return;
    var dir = ev && ev.detail ? ev.detail.direction : "CW";
    idx = (dir === "CW") ? ((idx + 1) % ITEMS.length) : ((idx - 1 + ITEMS.length) % ITEMS.length);
    buzz(15);
    refreshWheel();
  });

  window.addEventListener("tizenhwkey", function(ev) {
    if (ev.keyName === "back") {
      if (elModal.className === "show") closeModal();
      else {
        try { tizen.application.getCurrentApplication().exit(); } catch (e) {}
      }
    }
  });

  refreshWheel();
  pingFold();
  setInterval(pingFold, 12000);
})();
</script>
</body>
</html>
"""

    private const val WATCH_HOLOGRAM_HTML_TEMPLATE = """<!DOCTYPE html>
<html lang="fr">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=360, height=360, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
<title>YANIS Hologramme</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; -webkit-user-select: none; user-select: none; }
  html, body {
    width: 100%; height: 100%; overflow: hidden;
    background: #010409; color: #ECFCFF; font-family: sans-serif;
    display: flex; align-items: center; justify-content: center;
  }
  #stage {
    position: relative; width: 360px; height: 360px; border-radius: 50%;
    overflow: hidden; background: #020812;
  }
  #holoWrap {
    position: absolute; left: -14px; top: -14px;
    width: 388px; height: 388px;
    transform-style: preserve-3d;
    pointer-events: none;
  }
  #holoImg {
    width: 100%; height: 100%; object-fit: cover;
    filter: contrast(1.08) saturate(1.18) brightness(0.95);
  }
  #vignette {
    position: absolute; inset: 0; border-radius: 50%; pointer-events: none;
    background: radial-gradient(circle at 50% 44%,
      rgba(35,190,255,0.10) 0%,
      rgba(4,16,32,0.16) 56%,
      rgba(1,5,11,0.88) 92%,
      #010409 100%);
  }
  #hudCanvas {
    position: absolute; left: 0; top: 0; width: 360px; height: 360px;
    pointer-events: none;
  }
  #topChip {
    position: absolute; top: 18px; left: 50%; transform: translateX(-50%);
    padding: 3px 11px; border-radius: 12px;
    background: rgba(3, 12, 24, 0.78);
    border: 1px solid rgba(245, 184, 65, 0.60);
    font-size: 10px; font-weight: 800; letter-spacing: 1.4px; color: #F5B841;
    white-space: nowrap; pointer-events: none;
  }
  #dot {
    display: inline-block; width: 7px; height: 7px; border-radius: 50%;
    background: #F5B841; margin-right: 6px; vertical-align: middle;
  }
  #dot.ok { background: #39E58C; box-shadow: 0 0 7px #39E58C; }
  #clockDock {
    position: absolute; bottom: 20px; left: 50%; transform: translateX(-50%);
    padding: 5px 16px 7px 16px; border-radius: 18px;
    background: rgba(2, 10, 22, 0.80);
    border: 1px solid rgba(53, 214, 255, 0.55);
    box-shadow: 0 0 14px rgba(53, 214, 255, 0.28);
    text-align: center; pointer-events: none;
    transition: opacity 0.22s ease;
  }
  #timeRow {
    font-size: 31px; font-weight: 800; letter-spacing: 1.5px; line-height: 1;
    color: #F4FDFF; text-shadow: 0 0 12px rgba(53, 214, 255, 0.88);
  }
  #secSpan { font-size: 15px; color: #35D6FF; margin-left: 3px; font-weight: 700; }
  #dateRow {
    margin-top: 3px; font-size: 10px; font-weight: 700; letter-spacing: 1.7px;
    color: #F5B841;
  }
  #cmdPanel {
    display: none; position: absolute; left: 24px; right: 24px; bottom: 20px;
    flex-direction: column; align-items: center; gap: 5px;
  }
  #cmdPanel.show { display: flex; }
  #replyBubble {
    width: 266px; max-height: 60px; overflow-y: auto;
    padding: 6px 10px; border-radius: 13px;
    background: rgba(3, 13, 26, 0.90);
    border: 1px solid rgba(53, 214, 255, 0.55);
    font-size: 12px; line-height: 1.28; color: #E8FCFF; text-align: center;
  }
  #selectorRow {
    display: flex; align-items: center; justify-content: center; gap: 7px;
  }
  .navBtn {
    width: 34px; height: 34px; border-radius: 50%;
    border: 1.5px solid #35D6FF; background: rgba(7, 29, 50, 0.92);
    display: flex; align-items: center; justify-content: center;
  }
  #actBtn {
    min-width: 178px; padding: 6px 12px; border-radius: 18px;
    border: 1.8px solid #F5B841;
    background: linear-gradient(180deg, rgba(14,54,88,0.95) 0%, rgba(6,22,40,0.95) 100%);
    box-shadow: 0 0 14px rgba(53, 214, 255, 0.45);
    text-align: center;
  }
  #actTitle { font-size: 12.5px; font-weight: 800; color: #FFFFFF; letter-spacing: 0.5px; }
  #actZone { font-size: 9.5px; color: #F5B841; font-weight: 700; letter-spacing: 1.1px; }
  #tapStage {
    position: absolute; left: 48px; top: 42px; width: 264px; height: 216px;
    border-radius: 50%;
  }
  #modal {
    display: none; position: absolute; inset: 0; border-radius: 50%;
    background: rgba(2, 8, 16, 0.96);
    flex-direction: column; align-items: center; justify-content: center;
    padding: 34px; gap: 10px; z-index: 20;
  }
  #modal.show { display: flex; }
  #modal input {
    width: 248px; height: 42px; border-radius: 21px;
    border: 2px solid #35D6FF; background: #091B2E; color: #FFF;
    font-size: 16px; text-align: center; padding: 0 12px;
    -webkit-user-select: text; user-select: text;
  }
  .mBtn {
    padding: 8px 16px; border-radius: 18px; border: 1.5px solid #F5B841;
    background: #102B44; color: #FFF; font-size: 13.5px; font-weight: 700;
  }
</style>
</head>
<body>
<div id="stage">
  <div id="holoWrap"><img id="holoImg" src="/holo.jpg?v=86" alt="YANIS"/></div>
  <div id="vignette"></div>
  <video id="keepAwakeVid" src="/keepawake.webm" autoplay loop muted playsinline webkit-playsinline width="6" height="6" style="position:absolute;left:177px;top:177px;opacity:0.012;pointer-events:none;"></video>
  <audio id="ttsAudio" preload="none"></audio>
  <canvas id="hudCanvas" width="360" height="360"></canvas>

  <div id="topChip"><span id="dot"></span><span id="topTxt">YANIS HOLO</span></div>
  <div id="tapStage"></div>

  <div id="clockDock">
    <div id="timeRow"><span id="hmSpan">00:00</span><span id="secSpan">:00</span></div>
    <div id="dateRow">YANIS ARC 360</div>
  </div>

  <div id="cmdPanel">
    <div id="replyBubble">Tourne la lunette ou touche l'armure pour commander YANIS.</div>
    <div id="selectorRow">
      <button class="navBtn" id="btnPrev" aria-label="Precedent">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#ECFCFF" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"/></svg>
      </button>
      <div id="actBtn">
        <div id="actTitle">PARLER EN 1 CLIC</div>
        <div id="actZone">CASQUE · SANS CLAVIER</div>
      </div>
      <button class="navBtn" id="btnNext" aria-label="Suivant">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#ECFCFF" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"/></svg>
      </button>
    </div>
  </div>

  <div id="modal">
    <div style="font-size:13px;color:#F5B841;font-weight:800;">PARLER OU ECRIRE A YANIS</div>
    <input id="txtInput" type="text" placeholder="Micro du clavier montre..."/>
    <div style="display:flex;gap:10px;">
      <button class="mBtn" id="btnCancel">Annuler</button>
      <button class="mBtn" id="btnSend" style="border-color:#35D6FF;background:#0E4968;">Envoyer</button>
    </div>
  </div>
</div>
<script>
(function() {
  var DEFAULT_IP = "__DEFAULT_FOLD_IP__";
  var PORT = __DEFAULT_PORT__;
  var TOKEN = "__PAIR_TOKEN__";
  var cmdMode = __START_CMD__;

  var ZONES = [
    { label: "PARLER EN 1 CLIC", zone: "CASQUE · SANS CLAVIER", target: [180, 92], mode: "listen" },
    { label: "ETAT DU FOLD 5", zone: "REACTEUR · BATTERIE", target: [162, 183], cmd: "niveau de batterie" },
    { label: "LAMPE ON", zone: "BRAS DROIT · TORCHE", target: [240, 205], cmd: "allume la lampe" },
    { label: "LAMPE OFF", zone: "BRAS GAUCHE · TORCHE", target: [115, 205], cmd: "éteins la lampe" },
    { label: "MINUTEUR 5 MIN", zone: "CEINTURE · CHRONO", target: [176, 255], cmd: "mets un minuteur de 5 minutes" },
    { label: "STOP MINUTEUR", zone: "CEINTURE · STOP", target: [176, 255], cmd: "arrête le minuteur" },
    { label: "NOTIFICATIONS", zone: "COMMUNICATIONS", target: [220, 175], cmd: "lis-moi mes notifications" },
    { label: "CLAVIER MONTRE", zone: "TEXTE OU DICTEE TIZEN", target: [180, 92], mode: "ask" },
    { label: "VOIX MONTRE : OUI", zone: "HAUT-PARLEUR MONTRE", target: null, mode: "voice" },
    { label: "ECRAN FIXE : OUI", zone: "ANTI-VEILLE MONTRE", target: null, mode: "awake" },
    { label: "HOLOGRAMME PUR", zone: "CADRAN HORLOGE", target: null, mode: "clock" }
  ];

  var DAYS = ["DIM","LUN","MAR","MER","JEU","VEN","SAM"];
  var MONTHS = ["JAN","FEV","MAR","AVR","MAI","JUN","JUL","AOU","SEP","OCT","NOV","DEC"];

  var idx = 0;
  var thinking = false;
  var idleTimer = null;
  var lastBatSuffix = "";
  var keepAwake = true;
  var voiceOnWatch = true;
  try {
    if (window.localStorage) {
      if (localStorage.getItem("yanis_keep_awake") === "0") keepAwake = false;
      if (localStorage.getItem("yanis_voice_watch") === "0") voiceOnWatch = false;
    }
  } catch (e) {}
  var isHttpOrigin = (window.location && window.location.protocol.indexOf("http") === 0);
  var foldIp = (isHttpOrigin && window.location.hostname) ? window.location.hostname : DEFAULT_IP;

  var cv = document.getElementById("hudCanvas");
  var ctx = cv.getContext("2d");
  var holoWrap = document.getElementById("holoWrap");
  var holoImg = document.getElementById("holoImg");
  var keepVid = document.getElementById("keepAwakeVid");
  var ttsAudio = document.getElementById("ttsAudio");
  var audioUnlocked = false;
  var elDot = document.getElementById("dot");
  var elTop = document.getElementById("topTxt");
  var elClockDock = document.getElementById("clockDock");
  var elHm = document.getElementById("hmSpan");
  var elSec = document.getElementById("secSpan");
  var elDate = document.getElementById("dateRow");
  var elCmdPanel = document.getElementById("cmdPanel");
  var elReply = document.getElementById("replyBubble");
  var elActTitle = document.getElementById("actTitle");
  var elActZone = document.getElementById("actZone");
  var elModal = document.getElementById("modal");
  var elInput = document.getElementById("txtInput");

  if (!isHttpOrigin && foldIp) {
    holoImg.src = "http://" + foldIp + ":" + PORT + "/holo.jpg?v=86&token=" + encodeURIComponent(TOKEN);
    keepVid.src = "http://" + foldIp + ":" + PORT + "/keepawake.webm";
  }

  function updateTopLabel() {
    var wakeTag = (keepAwake && keepVid && !keepVid.paused) ? " · FIXE" : "";
    elTop.textContent = "YANIS HOLO" + lastBatSuffix + wakeTag;
  }

  function syncKeepAwake() {
    for (var z = 0; z < ZONES.length; z++) {
      if (ZONES[z].mode === "awake") {
        ZONES[z].label = keepAwake ? "ECRAN FIXE : OUI" : "ECRAN FIXE : NON";
      }
      if (ZONES[z].mode === "voice") {
        ZONES[z].label = voiceOnWatch ? "VOIX MONTRE : OUI" : "VOIX MONTRE : NON";
      }
    }
    if (keepAwake) {
      try { if (window.tizen && tizen.power) tizen.power.request("SCREEN", "SCREEN_NORMAL"); } catch (e) {}
      try { if (navigator.wakeLock && navigator.wakeLock.request) navigator.wakeLock.request("screen"); } catch (e) {}
      try {
        if (keepVid && keepVid.paused) {
          var p = keepVid.play();
          if (p && p.catch) {
            p.catch(function() {
              try {
                if (cv.captureStream && !keepVid.srcObject) {
                  keepVid.removeAttribute("src");
                  keepVid.srcObject = cv.captureStream(2);
                  keepVid.play();
                }
              } catch (e2) {}
            });
          }
        }
      } catch (e3) {}
    } else {
      try { if (window.tizen && tizen.power) tizen.power.release("SCREEN"); } catch (e) {}
      try { if (keepVid && !keepVid.paused) keepVid.pause(); } catch (e) {}
    }
    setTimeout(updateTopLabel, 150);
  }

  if (keepVid) {
    keepVid.addEventListener("ended", function() {
      if (keepAwake) { try { keepVid.currentTime = 0; keepVid.play(); } catch (e) {} }
    });
    keepVid.addEventListener("play", updateTopLabel);
    keepVid.addEventListener("pause", updateTopLabel);
  }
  document.addEventListener("touchstart", function() { if (keepAwake) syncKeepAwake(); }, false);
  document.addEventListener("visibilitychange", function() {
    if (!document.hidden && keepAwake) syncKeepAwake();
  });

  function pad(n) { return n < 10 ? ("0" + n) : ("" + n); }
  function buzz(ms) { try { if (navigator.vibrate) navigator.vibrate(ms); } catch (e) {} }

  function apiUrl(path) {
    if (isHttpOrigin) return path;
    return "http://" + foldIp + ":" + PORT + path + "?token=" + encodeURIComponent(TOKEN);
  }

  function scheduleAutoClock() {
    if (idleTimer) clearTimeout(idleTimer);
    if (cmdMode && !thinking) {
      idleTimer = setTimeout(function() { setMode(false); }, 20000);
    }
  }

  function setMode(wantCmd) {
    cmdMode = wantCmd;
    elCmdPanel.className = wantCmd ? "show" : "";
    elClockDock.style.opacity = wantCmd ? "0" : "1";
    refreshSelector();
    scheduleAutoClock();
  }

  function refreshSelector() {
    var it = ZONES[idx];
    elActTitle.textContent = it.label;
    elActZone.textContent = it.zone;
  }

  function pingFold() {
    var xhr = new XMLHttpRequest();
    xhr.open("GET", apiUrl("/status"), true);
    xhr.timeout = 6500;
    xhr.onload = function() {
      if (xhr.status === 200) {
        try {
          var j = JSON.parse(xhr.responseText);
          elDot.className = "ok";
          lastBatSuffix = (typeof j.phoneBattery === "number" && j.phoneBattery >= 0) ? (" · FOLD " + j.phoneBattery + "%") : "";
          updateTopLabel();
          if (j.lastReply && !elReply.dataset.edited) {
            elReply.textContent = j.lastReply;
          }
        } catch (e) {}
      }
    };
    xhr.send();
  }

  function unlockTtsGesture() {
    if (audioUnlocked || !ttsAudio) return;
    try {
      ttsAudio.muted = true;
      var pr = ttsAudio.play();
      if (pr && pr.catch) pr.catch(function() {});
      ttsAudio.pause();
      ttsAudio.muted = false;
      audioUnlocked = true;
    } catch (e) {}
  }

  function playReplyOnWatch() {
    if (!voiceOnWatch || !ttsAudio) return;
    try {
      ttsAudio.pause();
      var sep = apiUrl("/tts.wav").indexOf("?") >= 0 ? "&" : "?";
      ttsAudio.src = apiUrl("/tts.wav") + sep + "t=" + (new Date().getTime());
      ttsAudio.muted = false;
      ttsAudio.volume = 1.0;
      var p = ttsAudio.play();
      if (p && p.catch) p.catch(function() {});
    } catch (e) {}
  }

  function startDirectListen() {
    if (thinking) return;
    unlockTtsGesture();
    thinking = true;
    buzz(40);
    elReply.dataset.edited = "1";
    elReply.textContent = "PARLE MAINTENANT... (écoute directe sans clavier)";
    var xhr = new XMLHttpRequest();
    xhr.open("POST", apiUrl("/listen"), true);
    xhr.timeout = 28000;
    xhr.onload = function() {
      thinking = false;
      scheduleAutoClock();
      try {
        var j = JSON.parse(xhr.responseText);
        if (j.heard) {
          buzz(65);
          elDot.className = "ok";
          lastBatSuffix = (typeof j.phoneBattery === "number" && j.phoneBattery >= 0) ? (" · FOLD " + j.phoneBattery + "%") : "";
          updateTopLabel();
          elReply.textContent = "« " + j.heard + " » → " + (j.reply || "Exécuté.");
          if (j.hasAudio) playReplyOnWatch();
        } else {
          elReply.textContent = j.error || "Aucune parole entendue.";
        }
      } catch (e) {
        elReply.textContent = "Réponse vocale reçue.";
      }
    };
    xhr.onerror = xhr.ontimeout = function() {
      thinking = false;
      scheduleAutoClock();
      elReply.textContent = "Délai écoulé ou Z Fold 5 hors portée Wi-Fi.";
    };
    xhr.send("");
  }

  function sendCommand(text) {
    unlockTtsGesture();
    thinking = true;
    elReply.dataset.edited = "1";
    elReply.textContent = "Analyse : « " + text + " »...";
    var xhr = new XMLHttpRequest();
    xhr.open("POST", apiUrl("/command"), true);
    xhr.timeout = 25000;
    xhr.setRequestHeader("Content-Type", "application/json; charset=utf-8");
    xhr.onload = function() {
      thinking = false;
      scheduleAutoClock();
      try {
        var j = JSON.parse(xhr.responseText);
        if (j.ok) {
          buzz(65);
          elDot.className = "ok";
          lastBatSuffix = (typeof j.phoneBattery === "number" && j.phoneBattery >= 0) ? (" · FOLD " + j.phoneBattery + "%") : "";
          updateTopLabel();
          elReply.textContent = j.reply || "Commande exécutée.";
          if (j.hasAudio) playReplyOnWatch();
        } else {
          elReply.textContent = "Erreur : " + (j.error || xhr.status);
        }
      } catch (e) {
        elReply.textContent = "Réponse reçue.";
      }
    };
    xhr.onerror = xhr.ontimeout = function() {
      thinking = false;
      scheduleAutoClock();
      elDot.className = "";
      elReply.textContent = "Vérifie le Wi-Fi / Partage du Z Fold 5.";
    };
    xhr.send(JSON.stringify({ text: text }));
  }

  function triggerCurrentItem() {
    buzz(25);
    unlockTtsGesture();
    var it = ZONES[idx];
    if (it.mode === "clock") {
      setMode(false);
    } else if (it.mode === "listen") {
      startDirectListen();
    } else if (it.mode === "voice") {
      voiceOnWatch = !voiceOnWatch;
      try { if (window.localStorage) localStorage.setItem("yanis_voice_watch", voiceOnWatch ? "1" : "0"); } catch (e) {}
      syncKeepAwake();
      refreshSelector();
      elReply.dataset.edited = "1";
      elReply.textContent = voiceOnWatch
        ? "Voix activée sur le haut-parleur de ta Gear S3."
        : "Réponses muettes sur la montre.";
    } else if (it.mode === "awake") {
      keepAwake = !keepAwake;
      try { if (window.localStorage) localStorage.setItem("yanis_keep_awake", keepAwake ? "1" : "0"); } catch (e) {}
      syncKeepAwake();
      refreshSelector();
      elReply.dataset.edited = "1";
      elReply.textContent = keepAwake
        ? "Écran maintenu actif tant que l'Hologramme est ouvert."
        : "Veille normale rétablie (économie batterie montre).";
    } else if (it.mode === "ask") {
      elInput.value = "";
      elModal.className = "show";
      setTimeout(function() { elInput.focus(); }, 80);
    } else if (it.cmd) {
      sendCommand(it.cmd);
    }
  }

  document.getElementById("tapStage").addEventListener("click", function() {
    buzz(20);
    if (!cmdMode) setMode(true);
    else triggerCurrentItem();
  });

  document.getElementById("actBtn").addEventListener("click", triggerCurrentItem);
  document.getElementById("btnPrev").addEventListener("click", function() {
    idx = (idx - 1 + ZONES.length) % ZONES.length;
    buzz(15); refreshSelector(); scheduleAutoClock();
  });
  document.getElementById("btnNext").addEventListener("click", function() {
    idx = (idx + 1) % ZONES.length;
    buzz(15); refreshSelector(); scheduleAutoClock();
  });

  document.getElementById("btnCancel").addEventListener("click", function() {
    elModal.className = ""; elInput.blur(); scheduleAutoClock();
  });
  document.getElementById("btnSend").addEventListener("click", function() {
    var v = (elInput.value || "").trim();
    elModal.className = ""; elInput.blur();
    if (v) { setMode(true); sendCommand(v); }
  });

  document.addEventListener("rotarydetent", function(ev) {
    if (elModal.className === "show") return;
    if (!cmdMode) setMode(true);
    else {
      var dir = (ev && ev.detail && ev.detail.direction) ? ev.detail.direction : "CW";
      idx = (dir === "CW") ? ((idx + 1) % ZONES.length) : ((idx - 1 + ZONES.length) % ZONES.length);
      refreshSelector();
      scheduleAutoClock();
    }
    buzz(15);
  });

  function drawFrame(ts) {
    var now = new Date();
    elHm.textContent = pad(now.getHours()) + ":" + pad(now.getMinutes());
    elSec.textContent = ":" + pad(now.getSeconds());
    elDate.textContent = DAYS[now.getDay()] + " " + pad(now.getDate()) + " " + MONTHS[now.getMonth()];

    // Balancement 3D de l'Hologramme YANIS (-7.5° <-> +7.5°) + scintillement Stark
    var sway = Math.sin(ts / 1450) * 7.5;
    var bob = Math.sin(ts / 1100) * 2.5;
    var flick = ((ts % 3200) > 2740 && (ts % 3200) < 2810) ? 0.84 : 0.98;
    holoWrap.style.transform = "perspective(520px) rotateY(" + sway.toFixed(2) + "deg) translateY(" + bob.toFixed(1) + "px)";
    holoImg.style.opacity = thinking ? "1.0" : ("" + flick);

    ctx.clearRect(0, 0, 360, 360);
    var cx = 180, cy = 180;
    var s = now.getSeconds() + now.getMilliseconds() / 1000.0;

    // 1. Couronne horlogère extérieure 60 graduations Or / Cyan
    for (var i = 0; i < 60; i++) {
      var ang = (i * 6 - 90) * Math.PI / 180;
      var major = (i % 5 === 0);
      var r1 = major ? 162 : 167;
      var r2 = 175;
      ctx.strokeStyle = (i <= s) ? "#35D6FF" : (major ? "#F5B841" : "rgba(245,184,65,0.28)");
      ctx.lineWidth = major ? 2.8 : 1.2;
      ctx.beginPath();
      ctx.moveTo(cx + Math.cos(ang) * r1, cy + Math.sin(ang) * r1);
      ctx.lineTo(cx + Math.cos(ang) * r2, cy + Math.sin(ang) * r2);
      ctx.stroke();
    }

    // 2. Anneaux orbitaux rotatifs (comme IronHologram dans Hologram.kt)
    var rotCw = (ts / 32) % 360;
    ctx.save();
    ctx.translate(cx, cy);
    ctx.rotate(rotCw * Math.PI / 180);
    ctx.strokeStyle = thinking ? "#39E58C" : "rgba(53,214,255,0.72)";
    ctx.lineWidth = 2.0;
    var arcs = [[0.35, 1.50], [2.45, 3.15], [4.25, 5.70]];
    for (var aIdx = 0; aIdx < arcs.length; aIdx++) {
      ctx.beginPath();
      ctx.arc(0, 0, 154, arcs[aIdx][0], arcs[aIdx][1]);
      ctx.stroke();
    }
    ctx.restore();

    // 3. Réticule Arc Reactor aligné sur le réacteur thoracique lumineux (162, 183)
    var rx = 162 + sway * 0.7;
    var ry = 183 + bob * 0.5;
    var rPulse = 14 + Math.sin(ts / 300) * 2.5;
    ctx.strokeStyle = thinking ? "rgba(57,229,140,0.90)" : "rgba(53,214,255,0.78)";
    ctx.lineWidth = 1.4;
    ctx.beginPath(); ctx.arc(rx, ry, rPulse, 0, Math.PI * 2); ctx.stroke();
    ctx.setLineDash([4, 5]);
    ctx.beginPath(); ctx.arc(rx, ry, rPulse * 1.65, 0, Math.PI * 2); ctx.stroke();
    ctx.setLineDash([]);

    // 4. Viseur doré sur le module sélectionné quand la lunette tourne
    if (cmdMode && ZONES[idx] && ZONES[idx].target) {
      var tx = ZONES[idx].target[0] + sway * 0.6;
      var ty = ZONES[idx].target[1];
      ctx.strokeStyle = "rgba(245,184,65,0.90)";
      ctx.lineWidth = 1.6;
      ctx.beginPath(); ctx.arc(tx, ty, 22, 0, Math.PI * 2); ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(tx - 28, ty); ctx.lineTo(tx - 18, ty);
      ctx.moveTo(tx + 18, ty); ctx.lineTo(tx + 28, ty);
      ctx.moveTo(tx, ty - 28); ctx.lineTo(tx, ty - 18);
      ctx.moveTo(tx, ty + 18); ctx.lineTo(tx, ty + 28);
      ctx.stroke();
    }

    // 5. Faisceau de balayage holographique vertical (scanline)
    var scanY = 18 + ((ts % 3600) / 3600) * 324;
    var grad = ctx.createLinearGradient(0, scanY - 20, 0, scanY + 20);
    grad.addColorStop(0, "rgba(53,214,255,0)");
    grad.addColorStop(0.5, "rgba(53,214,255,0.24)");
    grad.addColorStop(1, "rgba(53,214,255,0)");
    ctx.fillStyle = grad;
    ctx.fillRect(0, scanY - 20, 360, 40);

    // 6. Particules holographiques en orbite
    var pt = ts / 55;
    ctx.fillStyle = "rgba(130,240,255,0.62)";
    for (var p = 0; p < 12; p++) {
      var pa = (p * 30 + pt * (1 + (p % 3) * 0.4)) * Math.PI / 180;
      var pr = 112 + Math.sin(pt * 0.05 + p) * 12;
      var px = cx + Math.cos(pa) * pr;
      var py = cy + Math.sin(pa) * (pr * 0.78);
      ctx.beginPath(); ctx.arc(px, py, 1.6, 0, Math.PI * 2); ctx.fill();
    }

    requestAnimationFrame(drawFrame);
  }

  syncKeepAwake();
  setInterval(function() { if (keepAwake) syncKeepAwake(); }, 4000);
  setMode(cmdMode);
  pingFold();
  setInterval(pingFold, 10000);
  requestAnimationFrame(drawFrame);
})();
</script>
</body>
</html>
"""
}
