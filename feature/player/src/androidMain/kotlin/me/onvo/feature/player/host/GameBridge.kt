package me.onvo.feature.player.host

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.play.contract.PlayError
import me.onvo.play.session.PagePort
import me.onvo.play.session.encodeGameMessageBatch
import org.json.JSONObject

/**
 * The only way between one page and the app. `relay.js` holds the other end and hides it from the
 * game before any of its code runs. Everything here happens on the main thread.
 *
 * @param name of the object in the page. Another one for each page, and the relay removes it.
 */
internal class GameBridge(
    private val webView: GameWebView,
    private val name: String,
    /** The page is loaded and its relay waits for messages. */
    private val onConnect: () -> Unit,
) : PagePort {
    @Volatile override var onMessage: ((message: String, gesture: Boolean) -> Unit)? = null

    /** Whether a touch counts right now. */
    var takesGestures = false

    /** When the batch was sent that the page has not taken yet. Null when it has taken all. */
    var waitingSince: Long? = null
        private set

    @Volatile private var reply: JavaScriptReplyProxy? = null
    private var taken: CompletableDeferred<Unit>? = null

    @Volatile private var isClosed = false

    /** Has to be called before the page is loaded. */
    fun install() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            // The sandbox gives the page no origin that could be named here. Nothing but the page
            // of the game ever loads in this view.
            WebViewCompat.addWebMessageListener(webView, name, setOf("*"), Listener())
        } else {
            webView.addJavascriptInterface(OldListener(), name)
        }
    }

    private inner class Listener : WebViewCompat.WebMessageListener {
        override fun onPostMessage(
            view: WebView,
            message: WebMessageCompat,
            sourceOrigin: Uri,
            isMainFrame: Boolean,
            replyProxy: JavaScriptReplyProxy,
        ) {
            if (!isMainFrame) return
            reply = replyProxy
            message.data?.let(::receive)
        }
    }

    /** For web views from before 2020. Calls arrive on a thread of the web view. */
    private inner class OldListener {
        private val main = Handler(Looper.getMainLooper())

        @JavascriptInterface
        fun postMessage(text: String) {
            main.post { receive(text) }
        }
    }

    private fun receive(text: String) {
        if (isClosed) return
        when {
            text == "c" -> onConnect()
            text == "a" -> {
                waitingSince = null
                taken?.complete(Unit)
            }
            text.startsWith("m0") -> onMessage?.invoke(text.substring(2), false)
            text.startsWith("m1") -> onMessage?.invoke(text.substring(2), takesGestures && webView.wasJustTouched)
        }
    }

    override suspend fun send(messages: List<String>) {
        if (isClosed) throw PlayError.connectionLost
        // Assemble the JSON array batch (and legacy JS escape if needed) off the main thread
        // before hopping to Dispatchers.Main.immediate for the actual WebView post.
        val batch = encodeGameMessageBatch(messages)
        val preQuotedLegacy = if (reply == null) "${name}push(${quoted(batch)})" else null
        withContext(Dispatchers.Main.immediate) {
            if (isClosed) throw PlayError.connectionLost
            val taken = CompletableDeferred<Unit>()
            this@GameBridge.taken = taken
            waitingSince = System.nanoTime()
            val activeReply = reply
            if (activeReply != null) {
                activeReply.postMessage(batch)
            } else {
                webView.evaluateJavascript(preQuotedLegacy ?: "${name}push(${quoted(batch)})", null)
            }
            taken.await()
        }
    }

    /** These two end a line in the JavaScript of old web views, also inside of a string. */
    private fun quoted(text: String) = JSONObject.quote(text).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

    fun close() {
        isClosed = true
        waitingSince = null
        taken?.completeExceptionally(PlayError.connectionLost)
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) webView.removeJavascriptInterface(name)
    }
}
