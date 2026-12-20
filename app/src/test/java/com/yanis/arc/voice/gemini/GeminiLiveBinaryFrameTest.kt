package com.yanis.arc.voice.gemini

import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GeminiLiveBinaryFrameTest {
    @Test fun binarySetupAndAudioAreDelivered() {
        val server = MockWebServer()
        val ready = CountDownLatch(1)
        val audio = CountDownLatch(1)
        val closed = CountDownLatch(1)
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, "")
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.countDown()
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                webSocket.send("""{"setupComplete":{}}""".encodeUtf8())
                webSocket.send("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAE="}}]}}}""".encodeUtf8())
            }
        }))
        server.start()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            // Remplace l'hôte UNIQUEMENT dans ce test, avec une clé fictive.
            chain.proceed(chain.request().newBuilder().url(server.url("/test")).build())
        }.build()
        val connection = GeminiLiveConnection(object : GeminiLiveConnection.Listener {
            override fun onReady() { ready.countDown() }
            override fun onEvent(event: GeminiLiveProtocol.Event) { if (event.audio.isNotEmpty()) audio.countDown() }
            override fun onClosed(message: String) { }
        }, client)
        try {
            connection.connectDirect("cle-fictive", "test", "Orus")
            assertTrue("la confirmation binaire doit être lue", ready.await(5, TimeUnit.SECONDS))
            assertTrue("l'audio binaire doit être lu", audio.await(5, TimeUnit.SECONDS))
        } finally {
            connection.stop()
            closed.await(5, TimeUnit.SECONDS)
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
            server.shutdown()
        }
    }
}
