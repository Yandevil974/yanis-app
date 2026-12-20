package com.yanis.handisport

import android.content.Context
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

object HandisportWifiServer {

    const val PORT = 8788
    @Volatile private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    @Synchronized
    fun start(ctx: Context): JSONObject {
        val appCtx = ctx.applicationContext
        if (serverSocket == null || serverSocket?.isClosed == true) {
            runCatching {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("0.0.0.0", PORT))
                serverSocket = ss
                pool.execute {
                    while (!ss.isClosed) {
                        val client = runCatching { ss.accept() }.getOrNull() ?: break
                        pool.execute { handleClient(appCtx, client) }
                    }
                }
            }
        }
        val ip = findLanIpv4()
        val running = serverSocket?.isClosed == false
        val url = if (running && ip != null) "http://$ip:$PORT" else ""
        return JSONObject()
            .put("running", running)
            .put("ip", ip ?: "")
            .put("port", PORT)
            .put("url", url)
    }

    fun getInfo(): JSONObject {
        val ip = findLanIpv4()
        val running = serverSocket?.isClosed == false
        val url = if (running && ip != null) "http://$ip:$PORT" else ""
        return JSONObject()
            .put("running", running)
            .put("ip", ip ?: "")
            .put("port", PORT)
            .put("url", url)
    }

    private fun findLanIpv4(): String? {
        return runCatching {
            val candidates = mutableListOf<String>()
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val ip = a.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            if (nif.name.startsWith("wlan") || nif.name.startsWith("ap") || nif.name.startsWith("swlan")) {
                                return ip
                            }
                            candidates.add(ip)
                        }
                    }
                }
            }
            candidates.firstOrNull()
        }.getOrNull()
    }

    private fun handleClient(ctx: Context, socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 10_000
            val input = BufferedInputStream(sock.getInputStream())
            val out = sock.getOutputStream()

            val headerBytes = ByteArrayOutputStream()
            var prev3 = 0; var prev2 = 0; var prev1 = 0
            while (headerBytes.size() < 32_768) {
                val b = input.read()
                if (b == -1) break
                headerBytes.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                prev3 = prev2; prev2 = prev1; prev1 = b
            }
            val headerStr = headerBytes.toString("UTF-8")
            val lines = headerStr.split("\r\n")
            val reqLine = lines.firstOrNull().orEmpty().split(" ")
            val method = reqLine.getOrNull(0).orEmpty().uppercase()
            val rawPath = reqLine.getOrNull(1).orEmpty().ifBlank { "/" }
            val path = rawPath.substringBefore("?")

            if (method == "OPTIONS") {
                sendResponse(out, 204, "text/plain", ByteArray(0))
                return
            }

            var contentLength = 0
            for (l in lines) {
                if (l.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = l.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }
            val bodyBytes = if (contentLength in 1..15_000_000) {
                val buf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(buf, readTotal, contentLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                buf.copyOf(readTotal)
            } else ByteArray(0)

            when {
                method == "GET" && path == "/chart.umd.js" -> {
                    val js = ctx.assets.open("chart.umd.js").use { it.readBytes() }
                    sendResponse(out, 200, "application/javascript; charset=utf-8", js)
                }
                method == "GET" && path == "/api/state" -> {
                    val st = HandisportEngine.loadOrInitState(ctx).toString()
                    sendResponse(out, 200, "application/json; charset=utf-8", st.toByteArray(Charsets.UTF_8))
                }
                method == "POST" && path == "/api/merge" -> {
                    val merged = HandisportEngine.mergeIncomingState(ctx, String(bodyBytes, Charsets.UTF_8))
                    sendResponse(out, 200, "application/json; charset=utf-8", merged.toString().toByteArray(Charsets.UTF_8))
                }
                method == "GET" && (path == "/seance" || path.startsWith("/seance/")) -> {
                    val sid = path.removePrefix("/seance").removePrefix("/").ifBlank { "latest" }
                        .replace(Regex("""[^a-zA-Z0-9_\-]"""), "")
                    val html = ctx.assets.open("yanis-handisport.html").use { it.readBytes().toString(Charsets.UTF_8) }
                    val injected = html.replace(
                        "<script src=\"chart.umd.js\"></script>",
                        "<script>window.__YH_PRINT_SEANCE_ID__=\"$sid\";</script><script src=\"/chart.umd.js\"></script>"
                    )
                    sendResponse(out, 200, "text/html; charset=utf-8", injected.toByteArray(Charsets.UTF_8))
                }
                else -> {
                    val html = ctx.assets.open("yanis-handisport.html").use { it.readBytes() }
                    sendResponse(out, 200, "text/html; charset=utf-8", html)
                }
            }
        }
    }

    private fun sendResponse(out: OutputStream, status: Int, contentType: String, body: ByteArray) {
        val reason = when (status) {
            200 -> "OK"
            204 -> "No Content"
            else -> "Error"
        }
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        if (body.isNotEmpty()) out.write(body)
        out.flush()
    }
}
