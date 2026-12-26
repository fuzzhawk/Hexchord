package io.github.fuzzhawk.hexchords

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import java.io.File
import kotlin.concurrent.thread

/** Hosts the Hex chords web app, bundled as assets, and gives it Android's file picker, share sheet and back button. */
class MainActivity : ComponentActivity() {

    lateinit var web: WebView
        private set

    /** The file being saved. On disk, because Android may close the app while the file picker is open. */
    private val pendingSave by lazy { File(cacheDir, "pending-save") }
    private var pendingOpen: ValueCallback<Array<Uri>>? = null

    private val saveFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null) toast("Cancelled. Nothing was saved.") else write(uri)
    }

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingOpen?.onReceiveValue(if (uri == null) null else arrayOf(uri))
        pendingOpen = null
    }

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = web.evaluateJavascript("hexBack()", null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))

        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        web = WebView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            addJavascriptInterface(Bridge(), "HexAndroid")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    assets.shouldInterceptRequest(request.url)

                // Nothing in the app links elsewhere, so the bridge is only ever exposed to our own page.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                    request.url.host != WebViewAssetLoader.DEFAULT_DOMAIN

                // Android can kill the page's process to free memory. Start again from the autosaved draft.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    recreate()
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                // Lets a connected MIDI controller play the pads. Everything else stays refused.
                override fun onPermissionRequest(request: PermissionRequest) {
                    val midi = PermissionRequest.RESOURCE_MIDI_SYSEX
                    if (midi in request.resources) request.grant(arrayOf(midi)) else request.deny()
                }

                override fun onShowFileChooser(
                    view: WebView,
                    callback: ValueCallback<Array<Uri>>,
                    params: FileChooserParams,
                ): Boolean {
                    pendingOpen?.onReceiveValue(null)
                    pendingOpen = callback
                    // Any type: file apps disagree on what a .json file is, and the web app checks the contents.
                    try {
                        openFile.launch(arrayOf("*/*"))
                    } catch (e: ActivityNotFoundException) {
                        pendingOpen = null
                        callback.onReceiveValue(null)
                        toast("This phone has no file picker.")
                    }
                    return true
                }
            }
        }
        setContentView(insetLayout(web))
        onBackPressedDispatcher.addCallback(this, back)
        web.loadUrl(PAGE)
    }

    override fun onStart() {
        super.onStart()
        web.onResume()
    }

    override fun onStop() {
        // Marks the page hidden, which android.js uses to stop playback.
        web.onPause()
        super.onStop()
    }

    override fun onDestroy() {
        pendingOpen?.onReceiveValue(null)
        pendingOpen = null
        web.destroy()
        super.onDestroy()
    }

    /** Keeps the page clear of the system bars, cutout and keyboard, with each strip coloured to match its neighbour. */
    private fun insetLayout(content: View): View {
        val top = View(this)
        val bottom = View(this).apply { setBackgroundColor(getColor(R.color.deep)) }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            addView(top, LinearLayout.LayoutParams(MATCH_PARENT, 0))
            addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bottom, LinearLayout.LayoutParams(MATCH_PARENT, 0))
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val safe = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime(),
                )
                view.setPadding(safe.left, 0, safe.right, 0)
                top.layoutParams = top.layoutParams.apply { height = safe.top }
                bottom.layoutParams = bottom.layoutParams.apply { height = safe.bottom }
                WindowInsetsCompat.CONSUMED
            }
        }
    }

    private fun write(uri: Uri) {
        thread {
            val saved = runCatching {
                val bytes = pendingSave.readBytes()
                checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }.isSuccess
            runOnUiThread { toast(if (saved) "Saved" else "Couldn’t save the file there. Try another folder.") }
        }
    }

    private fun share(files: List<Pair<String, ByteArray>>) {
        val dir = File(cacheDir, "share").apply { deleteRecursively(); mkdirs() }
        val uris = files.map { (name, bytes) ->
            val file = File(dir, File(name).name).apply { writeBytes(bytes) }
            FileProvider.getUriForFile(this, "$packageName.files", file)
        }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        send.type = "audio/midi"
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The clip is what carries read access through the share sheet to the chosen app.
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        startActivity(Intent.createChooser(send, null))
    }

    private fun toast(message: String) = Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()

    /** Called from assets/android.js, on a WebView thread. */
    private inner class Bridge {
        @JavascriptInterface
        fun save(name: String, data: String) {
            // Android adds a second extension (.mid.rtx) unless the type is the one it pairs with this extension.
            val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.'))
                ?: "application/octet-stream"
            pendingSave.writeBytes(Base64.decode(data, Base64.DEFAULT))
            runOnUiThread {
                val create = Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(type)
                    .putExtra(Intent.EXTRA_TITLE, name)
                try {
                    saveFile.launch(create)
                } catch (e: ActivityNotFoundException) {
                    toast("This phone has no file picker. Try Share instead.")
                }
            }
        }

        @JavascriptInterface
        fun share(json: String) {
            val list = JSONArray(json)
            val files = List(list.length()) { i ->
                val file = list.getJSONObject(i)
                file.getString("name") to Base64.decode(file.getString("data"), Base64.DEFAULT)
            }
            runOnUiThread { share(files) }
        }

        @JavascriptInterface
        fun haptic() = runOnUiThread { web.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }

        @JavascriptInterface
        fun backCloses(something: Boolean) = runOnUiThread { back.isEnabled = something }
    }

    private companion object {
        const val PAGE = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/index.html"
    }
}
