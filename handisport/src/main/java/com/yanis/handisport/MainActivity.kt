package com.yanis.handisport

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private var printWebView: WebView? = null
    private var pageReady = false
    private var pendingTargetJson: String? = null
    private var pickMode: String = "merge"
    private var dictationTarget: String = "dictee"
    private val sessionAiBusy = AtomicBoolean(false)

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val matches = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        val spoken = matches?.firstOrNull()?.trim().orEmpty()
        if (spoken.isNotBlank() && ::webView.isInitialized && pageReady) {
            val qTarget = JSONObject.quote(dictationTarget)
            val qText = JSONObject.quote(spoken)
            webView.evaluateJavascript("window.yhOnVoiceDictation && window.yhOnVoiceDictation($qTarget, $qText);", null)
        }
    }

    private val changeListener: () -> Unit = {
        runOnUiThread {
            if (::webView.isInitialized && pageReady) {
                webView.evaluateJavascript("window.yhReloadFromNative && window.yhReloadFromNative(true);", null)
            }
        }
    }

    private val jsonPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val text = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull() ?: return@registerForActivityResult
        val escapedText = JSONObject.quote(text)
        val escapedMode = JSONObject.quote(pickMode)
        webView.evaluateJavascript("window.yhOnPickedJson && window.yhOnPickedJson($escapedText, $escapedMode);", null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Démarre le serveur local Wi-Fi (:8788) pour l'impression et la synchro Ordi
        HandisportWifiServer.start(this)
        HandisportEngine.addChangeListener(changeListener)

        extractIntentTarget(intent)?.let { pendingTargetJson = it }

        val container = FrameLayout(this)
        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                textZoom = 100
            }
            addJavascriptInterface(YanisNativeBridge(), "YanisNative")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pageReady = true
                    pendingTargetJson?.let { target ->
                        pendingTargetJson = null
                        val quoted = JSONObject.quote(target)
                        view?.evaluateJavascript("setTimeout(function(){ window.yhOpenTarget && window.yhOpenTarget($quoted); }, 180);", null)
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val u = request?.url ?: return false
                    if (u.scheme == "file") return false
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, u)) }
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("Yanis Handisport")
                        .setMessage(message ?: "")
                        .setPositiveButton("OK") { _, _ -> result?.confirm() }
                        .setOnCancelListener { result?.cancel() }
                        .show()
                    return true
                }

                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("Confirmation")
                        .setMessage(message ?: "")
                        .setPositiveButton("OK") { _, _ -> result?.confirm() }
                        .setNegativeButton("Annuler") { _, _ -> result?.cancel() }
                        .setOnCancelListener { result?.cancel() }
                        .show()
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?,
                ): Boolean {
                    val input = EditText(this@MainActivity).apply { setText(defaultValue ?: "") }
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("Saisie")
                        .setMessage(message ?: "")
                        .setView(input)
                        .setPositiveButton("Valider") { _, _ -> result?.confirm(input.text?.toString() ?: "") }
                        .setNegativeButton("Annuler") { _, _ -> result?.cancel() }
                        .setOnCancelListener { result?.cancel() }
                        .show()
                    return true
                }
            }
        }
        container.addView(webView)
        setContentView(container)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!pageReady) {
                    finish()
                    return
                }
                webView.evaluateJavascript("(function(){ return !!(window.yhHandleBack && window.yhHandleBack()); })()") { res ->
                    if (res != "true") {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })

        webView.loadUrl("file:///android_asset/yanis-handisport.html")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val target = extractIntentTarget(intent) ?: return
        if (pageReady) {
            val quoted = JSONObject.quote(target)
            webView.evaluateJavascript("window.yhOpenTarget && window.yhOpenTarget($quoted);", null)
        } else {
            pendingTargetJson = target
        }
    }

    override fun onResume() {
        super.onResume()
        if (pageReady) {
            webView.evaluateJavascript("window.yhReloadFromNative && window.yhReloadFromNative(false);", null)
        }
    }

    override fun onDestroy() {
        HandisportEngine.removeChangeListener(changeListener)
        super.onDestroy()
    }

    private fun extractIntentTarget(intent: Intent?): String? {
        if (intent == null) return null
        val aid = intent.getStringExtra("open_athlete_id").orEmpty()
        val sid = intent.getStringExtra("open_seance_id").orEmpty()
        val view = intent.getStringExtra("open_view").orEmpty()
        val tab = intent.getStringExtra("open_tab").orEmpty()
        if (aid.isBlank() && sid.isBlank() && view.isBlank()) return null
        return JSONObject()
            .put("athleteId", aid)
            .put("seanceId", sid)
            .put("view", view)
            .put("tab", tab)
            .toString()
    }

    inner class YanisNativeBridge {

        @JavascriptInterface
        fun loadStateJson(): String = HandisportEngine.loadStateJson(this@MainActivity)

        @JavascriptInterface
        fun saveStateJson(json: String) {
            HandisportEngine.saveStateJson(this@MainActivity, json, notifyWebView = false)
        }

        @JavascriptInterface
        fun startWifiSyncServer(): String = HandisportWifiServer.start(this@MainActivity).toString()

        @JavascriptInterface
        fun requestSessionAi(requestId: String, text: String) {
            if (!requestId.matches(Regex("[a-zA-Z0-9-]{1,40}")) || text.isBlank() || text.length > 6000) return
            if (!sessionAiBusy.compareAndSet(false, true)) return
            Thread {
                val result = try {
                    val args = Bundle().apply { putString("text", text) }
                    val reply = contentResolver.call(Uri.parse("content://com.yanis.arc.sessionai"), "session_suggestion", null, args)
                    if (reply?.getBoolean("ok") == true) {
                        JSONObject().put("ok", true).put("text", reply.getString("text").orEmpty().take(8000))
                    } else {
                        JSONObject().put("ok", false).put("error", reply?.getString("error") ?: "YANIS ne répond pas. Vérifie que les deux applications sont à jour.")
                    }
                } catch (_: Exception) {
                    JSONObject().put("ok", false).put("error", "Impossible de joindre YANIS. Vérifie que les deux applications sont installées et à jour.")
                } finally {
                    sessionAiBusy.set(false)
                }
                runOnUiThread {
                    if (::webView.isInitialized && pageReady && !isFinishing) {
                        webView.evaluateJavascript("window.yhOnSessionAiResult && window.yhOnSessionAiResult(${JSONObject.quote(requestId)}, $result);", null)
                    }
                }
            }.start()
        }

        @JavascriptInterface
        fun startVoiceDictation(target: String?) {
            dictationTarget = target?.ifBlank { "dictee" } ?: "dictee"
            runOnUiThread {
                runCatching {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                        // Le moteur installé peut ignorer ces durées ; l'utilisateur peut reprendre la dictée.
                        if (dictationTarget == "seance5") {
                            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
                            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
                        }
                        putExtra(
                            RecognizerIntent.EXTRA_PROMPT,
                            if (dictationTarget == "seance5") "Dicte ta séance (ex : 5 jeunes en boccia et sarbacane)"
                            else "Dicte le résultat (ex : Léa vortex 14,50 15,20)"
                        )
                    }
                    speechLauncher.launch(intent)
                }
            }
        }

        @JavascriptInterface
        fun pickJsonFile(mode: String?) {
            pickMode = if (mode == "replace") "replace" else "merge"
            runOnUiThread {
                jsonPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        }

        @JavascriptInterface
        fun saveToDownloads(filename: String, content: String, mimeType: String?) {
            runCatching {
                val safeName = filename.replace(Regex("""[^a-zA-Z0-9._\-]"""), "_")
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType?.ifBlank { "application/octet-stream" } ?: "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/YanisHandisport")
                }
                val resolver = contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
                resolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            }
        }

        @JavascriptInterface
        fun shareFile(filename: String, content: String, mimeType: String?) {
            runOnUiThread {
                runCatching {
                    val safeName = filename.replace(Regex("""[^a-zA-Z0-9._\-]"""), "_")
                    val dir = File(cacheDir, "exports").apply { mkdirs() }
                    val outFile = File(dir, safeName)
                    outFile.writeText(content, Charsets.UTF_8)
                    val uri = FileProvider.getUriForFile(
                        this@MainActivity,
                        "$packageName.fileprovider",
                        outFile
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType?.substringBefore(";")?.ifBlank { "*/*" } ?: "*/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, safeName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Exporter $safeName"))
                }
            }
        }

        @JavascriptInterface
        fun printHtml(title: String?, htmlDoc: String) {
            runOnUiThread {
                val pwv = WebView(this@MainActivity).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = true
                }
                printWebView = pwv
                pwv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        val pm = getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                        val jobName = (title?.takeIf { it.isNotBlank() } ?: "Yanis Handisport").take(60)
                        val attrs = PrintAttributes.Builder()
                            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                            .build()
                        pm.print(jobName, pwv.createPrintDocumentAdapter(jobName), attrs)
                    }
                }
                pwv.loadDataWithBaseURL("file:///android_asset/", htmlDoc, "text/html", "UTF-8", null)
            }
        }

        @JavascriptInterface
        fun setKeepScreenOn(on: Boolean) {
            runOnUiThread {
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        @JavascriptInterface
        fun vibrate(ms: Long) {
            runCatching {
                val dur = ms.coerceIn(15L, 600L)
                val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                vib?.vibrate(VibrationEffect.createOneShot(dur, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }
}
