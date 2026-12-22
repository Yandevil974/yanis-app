package com.yanis.arc.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.BatteryManager
import com.yanis.arc.BuildConfig
import com.yanis.arc.R
import com.yanis.arc.ai.AiConfigStore
import com.yanis.arc.ai.AiProvider
import com.yanis.arc.ai.ArenaMode
import com.yanis.arc.data.ReminderStore
import com.yanis.arc.data.TimerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

/**
 * SERVEUR LOCAL MONTRE (v63 — port 8765 par défaut).
 *
 * Permet à la vraie application Tizen `.wgt` installée sur la Samsung Gear S3
 * de dialoguer directement avec YANIS sur le Z Fold 5 lorsque les deux appareils
 * sont sur le même Wi-Fi ou sur le partage de connexion du Z Fold 5.
 *
 * Accès : montre reconnue ([WatchAccess], accord à la voix) ou jeton. Le Wi-Fi seul ne suffit plus.
 * Authentification obligatoire par jeton à 6 chiffres (`?token=...` ou en-tête `X-Yanis-Token`)
 * généré dans `SecureStore`. Seul `/ping` répond sans jeton pour la détection réseau.
 */
object GearLocalServer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    @Volatile
    var boundPort: Int = 0
        private set

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    var lastWebUiHitMs: Long = 0L
        private set

    @Volatile
    var lastWebUiPeer: String = ""
        private set

    @Volatile
    private var cachedHoloPng: ByteArray? = null

    @Volatile
    private var cachedKeepAwakeWebm: ByteArray? = null

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed && it.isBound } == true

    /** Démarre ou arrête le serveur selon le réglage enregistré. */
    @Synchronized
    fun sync(context: Context) {
        val appCtx = context.applicationContext
        if (GearWatchPrefs.isLocalServerEnabled(appCtx)) {
            start(appCtx, GearWatchPrefs.serverPort(appCtx))
        } else {
            stop()
        }
    }

    @Synchronized
    fun start(context: Context, port: Int = GearWatchPrefs.DEFAULT_PORT): Boolean {
        val appCtx = context.applicationContext
        if (isRunning && boundPort == port) return true
        stop()

        return try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress("0.0.0.0", port), 16)
            serverSocket = ss
            boundPort = port
            lastError = null

            acceptJob = scope.launch {
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch {
                        handleClient(appCtx, client)
                    }
                }
            }
            true
        } catch (e: Exception) {
            lastError = e.message ?: e.javaClass.simpleName
            boundPort = 0
            false
        }
    }

    @Synchronized
    fun stop() {
        runCatching { acceptJob?.cancel() }
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundPort = 0
    }

    private suspend fun handleClient(appCtx: Context, socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val out = s.getOutputStream()

                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawTarget = parts[1]

                var contentLength = 0
                var headerToken = ""
                var cookie = ""
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val k = line.substring(0, idx).trim().lowercase()
                        val v = line.substring(idx + 1).trim()
                        if (k == "content-length") contentLength = v.toIntOrNull() ?: 0
                        if (k == "x-yanis-token") headerToken = v
                        if (k == "cookie") cookie = v
                    }
                }

                if (method == "OPTIONS") {
                    writeJson(out, 204, "")
                    return
                }

                val qIdx = rawTarget.indexOf('?')
                val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
                val query = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""
                val queryParams = parseQuery(query)

                if (path == "/ping") {
                    val json = JSONObject()
                        .put("ok", true)
                        .put("app", "YANIS")
                        .put("version", BuildConfig.VERSION_NAME)
                        .put("port", boundPort)
                    writeJson(out, 200, json.toString())
                    return
                }

                // Image carrée haute vitesse de l'hologramme YANIS (edith_model recadré buste + réacteur)
                if (method == "GET" && (path == "/holo.jpg" || path == "/holo.png" || path == "/holo")) {
                    lastWebUiHitMs = System.currentTimeMillis()
                    lastWebUiPeer = s.inetAddress?.hostAddress.orEmpty()
                    val jpg = getOrBuildHoloJpg(appCtx)
                    if (jpg != null) {
                        writeBinary(out, "image/png", jpg)
                    } else {
                        writeJson(out, 404, "{\"ok\":false}")
                    }
                    return
                }

                // Micro-flux vidéo muet anti-veille pour maintenir l'écran de la Gear S3 allumé dans Samsung Internet
                if (method == "GET" && path == "/keepawake.webm") {
                    val webm = cachedKeepAwakeWebm ?: runCatching {
                        appCtx.assets.open("keepawake.webm").use { it.readBytes() }.also { cachedKeepAwakeWebm = it }
                    }.getOrNull()
                    if (webm != null) {
                        writeBinary(out, "video/webm", webm)
                    } else {
                        writeJson(out, 404, "{\"ok\":false}")
                    }
                    return
                }

                val now = System.currentTimeMillis()
                val peer = s.inetAddress?.hostAddress.orEmpty()
                val isWebUiRoute = method == "GET" &&
                    (path == "/" || path == "/hologramme" || path == "/app" || path == "/cadran")
                val known = WatchAccess.same(WatchAccess.cookieValue(cookie), WatchAccess.secret(appCtx))
                val given = headerToken.ifBlank { queryParams["token"].orEmpty() }.trim()
                val allowed = known || WatchAccess.gate.tokenOk(given, GearWatchPrefs.watchToken(appCtx), now) ||
                    (isWebUiRoute && WatchAccess.gate.takeApproval(peer, now))
                if (!allowed) {
                    if (isWebUiRoute) writeHtml(out, 200, WatchAccess.waitingHtml(WatchAccess.gate.ask(peer, now)))
                    else writeJson(out, 401, JSONObject().put("ok", false).put("error", "Montre non autorisée. Dis à YANIS : autorise la montre.").toString())
                    return
                }

                when {
                    isWebUiRoute -> {
                        lastWebUiHitMs = System.currentTimeMillis()
                        lastWebUiPeer = s.inetAddress?.hostAddress.orEmpty()
                        val wantCmdFirst = queryParams["mode"] == "cmd"
                        writeHtml(out, 200, GearWgtPackages.renderWatchHologramHtml(appCtx, wantCmdFirst),
                            if (known) null else WatchAccess.setCookie(appCtx))
                    }

                    method == "GET" && path == "/tts.wav" -> {
                        val wav = GearWatchExecutor.latestTtsWav
                        if (wav != null && wav.size > 64) {
                            writeBinary(out, "audio/wav", wav, cacheable = false)
                        } else {
                            writeJson(out, 404, "{\"ok\":false}")
                        }
                    }

                    method == "GET" && path == "/status" -> {
                        writeJson(out, 200, buildStatusJson(appCtx).toString())
                    }

                    method == "POST" && path == "/listen" -> {
                        val listenRes = GearWatchVoiceCapture.listenOnce(appCtx)
                        if (!listenRes.ok || listenRes.heard.isBlank()) {
                            val errPayload = buildStatusJson(appCtx)
                                .put("ok", false)
                                .put("heard", "")
                                .put("error", listenRes.error ?: "Aucune voix entendue.")
                            writeJson(out, 200, errPayload.toString())
                        } else {
                            val res = GearWatchExecutor.execute(appCtx, listenRes.heard, "Voix 1-clic Gear S3")
                            val payload = buildStatusJson(appCtx)
                                .put("ok", res.ok)
                                .put("heard", listenRes.heard)
                                .put("reply", res.spoken)
                                .put("replyEngine", res.engine)
                                .put("hasAudio", res.hasAudio)
                            writeJson(out, 200, payload.toString())
                        }
                    }

                    method == "POST" && path == "/command" -> {
                        val safeLen = contentLength.coerceIn(0, 16_384)
                        val buf = CharArray(safeLen)
                        var readTotal = 0
                        while (readTotal < safeLen) {
                            val r = reader.read(buf, readTotal, safeLen - readTotal)
                            if (r <= 0) break
                            readTotal += r
                        }
                        val bodyStr = String(buf, 0, readTotal)
                        val cmdText = runCatching {
                            JSONObject(bodyStr).optString("text", "")
                        }.getOrDefault(bodyStr).trim()

                        val res = GearWatchExecutor.execute(appCtx, cmdText, "Appli Gear S3 (Wi-Fi)")
                        val payload = buildStatusJson(appCtx)
                            .put("ok", res.ok)
                            .put("reply", res.spoken)
                            .put("replyEngine", res.engine)
                            .put("hasAudio", res.hasAudio)
                        writeJson(out, 200, payload.toString())
                    }

                    else -> {
                        val nf = JSONObject().put("ok", false).put("error", "Route inconnue : $path")
                        writeJson(out, 404, nf.toString())
                    }
                }
            }
        }
    }

    private fun buildStatusJson(appCtx: Context): JSONObject {
        val bm = appCtx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val bat = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 }.getOrDefault(-1)
        val charging = runCatching { bm?.isCharging == true }.getOrDefault(false)

        val ai = runCatching { AiConfigStore.load(appCtx) }.getOrNull()
        val engine = ai?.activeEngineLabel() ?: "MOTEUR LOCAL"

        val timerRemSec = (TimerStore.remainingMs(appCtx) / 1000L).toInt()
        val swSec = if (TimerStore.stopwatchRunning(appCtx)) {
            (TimerStore.stopwatchElapsedMs(appCtx) / 1000L).toInt()
        } else 0
        val remindersCount = runCatching { ReminderStore.pendingItems(appCtx).size }.getOrDefault(0)
        val last = GearWatchPrefs.lastExchange(appCtx)

        return JSONObject()
            .put("ok", true)
            .put("phoneBattery", bat)
            .put("phoneCharging", charging)
            .put("engine", engine)
            .put("timerRemainingSec", timerRemSec)
            .put("timerLabel", TimerStore.label(appCtx))
            .put("stopwatchSec", swSec)
            .put("remindersCount", remindersCount)
            .put("lastQuery", last?.query.orEmpty())
            .put("lastReply", last?.reply.orEmpty())
            .put("lastTime", last?.formattedTime.orEmpty())
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val out = HashMap<String, String>()
        for (pair in query.split("&")) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault("")
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault("")
                if (k.isNotEmpty()) out[k] = v
            }
        }
        return out
    }

    private fun writeJson(out: OutputStream, status: Int, body: String) {
        val statusText = when (status) {
            200 -> "OK"
            204 -> "No Content"
            401 -> "Unauthorized"
            404 -> "Not Found"
            else -> "Error"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, X-Yanis-Token\r\n")
            append("Connection: close\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        if (bytes.isNotEmpty()) out.write(bytes)
        out.flush()
    }

    private fun writeHtml(out: OutputStream, status: Int, html: String, cookie: String? = null) {
        val statusText = if (status == 200) "OK" else "Error"
        val bytes = html.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Cache-Control: no-store\r\n")
            if (cookie != null) append("Set-Cookie: $cookie\r\n")
            append("Connection: close\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun writeBinary(out: OutputStream, contentType: String, bytes: ByteArray, cacheable: Boolean = true) {
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            append(if (cacheable) "Cache-Control: public, max-age=86400\r\n" else "Cache-Control: no-store\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    /** Le cœur du réacteur Mark VI (même photo que l'écran du téléphone), bords fondus, en PNG transparent. */
    private fun getOrBuildHoloJpg(appCtx: Context): ByteArray? {
        cachedHoloPng?.let { return it }
        return runCatching {
            val raw = BitmapFactory.decodeResource(appCtx.resources, R.drawable.reactor_mark6_bg) ?: return null
            val core = 262
            val left = (1024 - core).coerceAtLeast(0)
            val top = (581 - core).coerceAtLeast(0)
            val side = (core * 2).coerceAtMost(minOf(raw.width - left, raw.height - top))
            val cropped = Bitmap.createBitmap(raw, left, top, side, side)
            val out = Bitmap.createScaledBitmap(cropped, 440, 440, true).copy(Bitmap.Config.ARGB_8888, true)
            val canvas = android.graphics.Canvas(out)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    220f, 220f, 220f, intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0x00000000),
                    floatArrayOf(0f, 0.7f, 1f), android.graphics.Shader.TileMode.CLAMP
                )
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            }
            canvas.drawRect(0f, 0f, 440f, 440f, paint)
            val bos = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.PNG, 100, bos)
            cropped.recycle(); raw.recycle()
            bos.toByteArray().also { cachedHoloPng = it }
        }.getOrNull()
    }
}
