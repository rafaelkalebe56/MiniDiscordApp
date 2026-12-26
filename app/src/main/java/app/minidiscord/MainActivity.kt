package app.minidiscord

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class CallWebView(context: Context) : WebView(context) {
    var inCall = false

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(if (inCall) View.VISIBLE else visibility)
    }
}

class MainActivity : Activity() {
    private var web: CallWebView? = null
    private var reply: JavaScriptReplyProxy? = null
    private var files: ValueCallback<Array<Uri>>? = null
    private var fullscreen: View? = null
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null
    private val prefs by lazy { getSharedPreferences("app", MODE_PRIVATE) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        requestPermissions(wanted.toTypedArray(), 1)
        Bridge.event = { name -> runOnUiThread { reply?.postMessage(name) } }
        Bridge.frame = { bytes -> runOnUiThread { reply?.postMessage(bytes) } }
        val url = prefs.getString("url", null)
        if (url == null) setup(null) else open(url)
    }

    private fun origin(value: String): String? {
        val uri = Uri.parse(value.trim())
        val host = uri.host ?: return null
        val local = host == "127.0.0.1" || host == "localhost"
        if (uri.scheme != "https" && !(uri.scheme == "http" && local)) return null
        return "${uri.scheme}://$host" + if (uri.port > 0) ":${uri.port}" else ""
    }

    private fun setup(problem: String?) {
        close()
        val pad = (24 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        }
        box.addView(ImageView(this).apply { setImageResource(R.drawable.ic_foreground) }, ViewGroup.LayoutParams(pad * 7, pad * 7))
        box.addView(TextView(this).apply {
            text = problem ?: "Cole o link do servidor"
            textSize = 18f
            gravity = Gravity.CENTER
        })
        val input = EditText(this).apply {
            hint = "https://..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(prefs.getString("url", ""))
        }
        box.addView(input, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        box.addView(Button(this).apply {
            text = "Conectar"
            setOnClickListener {
                val url = origin(input.text.toString())
                if (url == null) input.error = "Use um link https ou http://127.0.0.1:8080"
                else {
                    prefs.edit().putString("url", url).apply()
                    open(url)
                }
            }
        })
        box.addView(Button(this).apply {
            text = "Licenças"
            setOnClickListener { licenses() }
        })
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            fitsSystemWindows = true
            addView(box)
        })
    }

    private fun licenses() {
        val content = assets.open("licenses.txt").bufferedReader().use { it.readText() }
        AlertDialog.Builder(this).setTitle("Licenças").setMessage(content).setPositiveButton("Fechar", null).show()
    }

    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    private fun open(url: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)
        ) {
            setup("Atualize o Android System WebView para usar o app.")
            return
        }
        close()
        val view = CallWebView(this)
        web = view
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.mediaPlaybackRequiresUserGesture = false
        view.settings.allowFileAccess = false
        val rules = setOf(url)
        WebViewCompat.addWebMessageListener(view, "MiniNative", rules) { _, message, _, mainFrame, proxy ->
            if (mainFrame) {
                reply = proxy
                when (message.data) {
                    "share" -> askShare()
                    "stop" -> service(CallService.STOP_SHARE)
                    "ack" -> Bridge.videoReady = true
                    "call-on" -> {
                        view.inCall = true
                        service(null)
                    }
                    "call-off" -> {
                        view.inCall = false
                        stopService(Intent(this, CallService::class.java))
                    }
                }
            }
        }
        WebViewCompat.addDocumentStartJavaScript(view, assets.open("bridge.js").bufferedReader().use { it.readText() }, rules)
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                if (origin(request.url.toString()) == url) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                } catch (_: ActivityNotFoundException) {
                }
                return true
            }

            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) v.post { setup("Sem conexão com o servidor") }
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    if (origin(request.origin.toString()) == url && PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    } else request.deny()
                }
            }

            override fun onShowFileChooser(v: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                files?.onReceiveValue(null)
                files = callback
                return try {
                    startActivityForResult(params.createIntent(), FILES)
                    true
                } catch (_: ActivityNotFoundException) {
                    files = null
                    false
                }
            }

            override fun onShowCustomView(custom: View, callback: CustomViewCallback) {
                fullscreen = custom
                fullscreenDone = callback
                (window.decorView as FrameLayout).addView(custom)
            }

            override fun onHideCustomView() {
                fullscreen?.let { (window.decorView as FrameLayout).removeView(it) }
                fullscreen = null
                fullscreenDone = null
            }
        }
        setContentView(FrameLayout(this).apply {
            fitsSystemWindows = true
            addView(view)
        })
        view.loadUrl(url)
    }

    private fun service(action: String?) {
        val intent = Intent(this, CallService::class.java).setAction(action)
        try {
            if (action == CallService.STOP_SHARE) startService(intent) else startForegroundService(intent)
        } catch (_: IllegalStateException) {
        }
    }

    private fun askShare() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(manager.createScreenCaptureIntent(), SCREEN)
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (code == FILES) {
            files?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data))
            files = null
        }
        if (code == SCREEN) {
            if (result == RESULT_OK && data != null) {
                startForegroundService(Intent(this, CallService::class.java).setAction(CallService.SHARE).putExtra(CallService.DATA, data))
            } else reply?.postMessage("denied")
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AlertDialog.Builder(this).setMessage("Sem a permissão de microfone os outros não vão ouvir você.")
                .setPositiveButton("Entendi", null).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (fullscreen != null) {
            fullscreenDone?.onCustomViewHidden()
            return
        }
        if (web == null) {
            moveTaskToBack(true)
            return
        }
        val options = arrayOf("Minimizar", "Trocar link", "Licenças")
        AlertDialog.Builder(this).setItems(options) { _, choice ->
            when (choice) {
                0 -> moveTaskToBack(true)
                1 -> setup(null)
                2 -> licenses()
            }
        }.show()
    }

    private fun close() {
        stopService(Intent(this, CallService::class.java))
        reply = null
        web?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        web = null
    }

    override fun onDestroy() {
        close()
        Bridge.event = null
        Bridge.frame = null
        super.onDestroy()
    }

    private companion object {
        const val FILES = 2
        const val SCREEN = 3
    }
}
