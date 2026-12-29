@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package me.onvo.feature.player.host

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import kotlin.time.TimeSource
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readValue
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.onvo.feature.player.session.IosBundleStore
import me.onvo.play.session.GameSession
import me.onvo.play.session.PageConnection
import me.onvo.play.session.PagePort
import me.onvo.play.session.connect
import me.onvo.play.session.encodeGameMessageBatch
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.WebKit.WKContentRuleListStore
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKURLSchemeHandlerProtocol
import platform.WebKit.WKURLSchemeTaskProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

/** Isolated HTML document (and optional disk folder of unpacked archive files) ready to run inside [IosWebGameHost]. */
internal class IosGameDocument(
    val html: String,
    val title: String,
    val filesDir: String? = null,
) : GameDocument {
    override fun close() = Unit
}

/**
 * Sandboxed iOS `WKWebView` game host matching ONVO 4.0 security rules (`apps/ios/README.md`):
 * - Non-persistent data store (zero ONVO auth tokens or shared cookies).
 * - Serves unpacked disk-cached game files through `onvo-game://sandbox/` via `WKURLSchemeHandlerProtocol`
 *   with exact MIME types and strict `no-store` / `nosniff` headers.
 * - Blocks all external network loads via `WKContentRuleList` (allowing ONLY `onvo-game://sandbox/...`)
 *   AND `WKNavigationDelegate`; without the compiled content rule list, no game starts.
 * - Relays ONVO game messages between the isolated page and [GameSession], and tracks
 *   trusted input timestamps for PlayActivity idle cutoffs.
 */
internal class IosWebGameHost(
    private val session: GameSession,
) : GameHost {
    override var onStop: (() -> Unit)? = null
    override var presence: GameHost.Presence = GameHost.Presence.Covered
        set(value) {
            if (field == value) return
            field = value
            updateSuspension()
        }
    override var isAsleep: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateSuspension()
        }

    private var document: IosGameDocument? = null
    private var connection: PageConnection? = null
    private var isSuspended = false
    private var lastInputMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var pendingAck: CompletableDeferred<Unit>? = null
    override val hasPage: Boolean get() = document != null
    override val idleMs: Long? get() = lastInputMark?.elapsedNow()?.inWholeMilliseconds

    private val port =
        object : PagePort {
            override var onMessage: ((message: String, gesture: Boolean) -> Unit)? = null

            override suspend fun send(messages: List<String>) {
                val batch = encodeGameMessageBatch(messages)
                val encoded = Json.encodeToString(batch)
                val ack = CompletableDeferred<Unit>()
                withContext(Dispatchers.Main) {
                    pendingAck = ack
                    webView.evaluateJavaScript("window.__onvoPush && window.__onvoPush($encoded);") { _, error ->
                        if (error != null) {
                            ack.completeExceptionally(IllegalStateException(error.localizedDescription))
                        }
                    }
                }
                ack.await()
            }
        }

    private val schemeHandler =
        object : NSObject(), WKURLSchemeHandlerProtocol {
            @ObjCSignatureOverride
            override fun webView(
                webView: WKWebView,
                startURLSchemeTask: WKURLSchemeTaskProtocol,
            ) {
                val url = startURLSchemeTask.request.URL
                val doc = document
                if (url == null || doc == null || url.host != "sandbox") {
                    startURLSchemeTask.didFailWithError(NSError.errorWithDomain("me.onvo.play", 404, null))
                    return
                }
                val rel = url.path?.removePrefix("/")?.takeIf(String::isNotEmpty) ?: "index.html"
                val (data, mime) =
                    if (rel == "index.html" && doc.filesDir == null) {
                        bytesToNSData(doc.html.encodeToByteArray()) to "text/html; charset=utf-8"
                    } else if (doc.filesDir != null) {
                        val safe = IosBundleStore.sanitizeRelativePath(rel)
                        if (safe == null) {
                            startURLSchemeTask.didFailWithError(NSError.errorWithDomain("me.onvo.play", 403, null))
                            return
                        }
                        val diskData = NSData.dataWithContentsOfFile("${doc.filesDir}/$safe")
                        if (diskData != null) {
                            diskData to IosBundleStore.mimeTypeOf(safe)
                        } else if (safe == "index.html") {
                            bytesToNSData(doc.html.encodeToByteArray()) to "text/html; charset=utf-8"
                        } else {
                            startURLSchemeTask.didFailWithError(NSError.errorWithDomain("me.onvo.play", 404, null))
                            return
                        }
                    } else {
                        startURLSchemeTask.didFailWithError(NSError.errorWithDomain("me.onvo.play", 404, null))
                        return
                    }
                val response =
                    NSHTTPURLResponse(
                        uRL = url,
                        statusCode = 200,
                        HTTPVersion = "HTTP/1.1",
                        headerFields =
                            mapOf(
                                "Content-Type" to mime,
                                "Content-Length" to data.length.toString(),
                                "Cache-Control" to "no-store",
                                "X-Content-Type-Options" to "nosniff",
                                "Referrer-Policy" to "no-referrer",
                            ),
                    )
                startURLSchemeTask.didReceiveResponse(response)
                startURLSchemeTask.didReceiveData(data)
                startURLSchemeTask.didFinish()
            }

            @ObjCSignatureOverride
            override fun webView(
                webView: WKWebView,
                stopURLSchemeTask: WKURLSchemeTaskProtocol,
            ) = Unit
        }

    private val bridgeHandler =
        object : NSObject(), WKScriptMessageHandlerProtocol {
            override fun userContentController(
                userContentController: WKUserContentController,
                didReceiveScriptMessage: WKScriptMessage,
            ) {
                val raw = didReceiveScriptMessage.body as? String ?: return
                when {
                    raw == "i" -> lastInputMark = TimeSource.Monotonic.markNow()
                    raw == "c" -> {
                        connection?.close()
                        connection = session.connect(port)
                    }
                    raw == "a" -> {
                        pendingAck?.complete(Unit)
                        pendingAck = null
                    }
                    raw.startsWith("m1") -> {
                        lastInputMark = TimeSource.Monotonic.markNow()
                        port.onMessage?.invoke(raw.substring(2), presence == GameHost.Presence.Interactive)
                    }
                    raw.startsWith("m0") -> {
                        port.onMessage?.invoke(raw.substring(2), false)
                    }
                }
            }
        }

    val webView: WKWebView =
        WKWebView(
            frame = CGRectZero.readValue(),
            configuration =
                WKWebViewConfiguration().apply {
                    websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
                    allowsInlineMediaPlayback = true
                    setURLSchemeHandler(schemeHandler, forURLScheme = "onvo-game")
                    userContentController.addUserScript(
                        WKUserScript(
                            source = RELAY_AND_ACTIVITY_SCRIPT,
                            injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                            forMainFrameOnly = true,
                        ),
                    )
                    userContentController.addScriptMessageHandler(bridgeHandler, name = BRIDGE_HANDLER)
                },
        ).apply {
            opaque = true
            scrollView.scrollEnabled = false
        }

    private val navGuard =
        object : NSObject(), WKNavigationDelegateProtocol {
            override fun webView(
                webView: WKWebView,
                decidePolicyForNavigationAction: WKNavigationAction,
                decisionHandler: (WKNavigationActionPolicy) -> Unit,
            ) {
                val url = decidePolicyForNavigationAction.request.URL?.absoluteString.orEmpty()
                val allowed = url == "about:blank" || url.startsWith("data:") || url.startsWith("onvo-game://sandbox/")
                decisionHandler(
                    if (allowed) {
                        WKNavigationActionPolicy.WKNavigationActionPolicyAllow
                    } else {
                        WKNavigationActionPolicy.WKNavigationActionPolicyCancel
                    },
                )
            }

            override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
                connection?.close()
                connection = null
                onStop?.invoke()
            }
        }

    init {
        webView.navigationDelegate = navGuard
    }

    private fun updateSuspension() {
        val sleeps = presence == GameHost.Presence.Paused || isAsleep
        if (sleeps != isSuspended) {
            isSuspended = sleeps
            session.setPageSuspended(sleeps)
        }
    }

    override fun load(document: GameDocument) {
        val doc = document as? IosGameDocument ?: return
        connection?.close()
        connection = null
        pendingAck?.cancel()
        pendingAck = null
        this.document = doc
        // Compile strict block-external-network WKContentRuleList BEFORE loading any game.
        WKContentRuleListStore.defaultStore()?.compileContentRuleListForIdentifier(
            identifier = "me.onvo.play.block-external-v2",
            encodedContentRuleList = BLOCK_EXTERNAL_NETWORK_RULES,
        ) { ruleList, _ ->
            if (ruleList == null) {
                onStop?.invoke()
                return@compileContentRuleListForIdentifier
            }
            webView.configuration.userContentController.removeAllContentRuleLists()
            webView.configuration.userContentController.addContentRuleList(ruleList)
            if (doc.filesDir != null) {
                val rootUrl = NSURL.URLWithString("onvo-game://sandbox/")
                if (rootUrl != null) {
                    webView.loadRequest(NSURLRequest.requestWithURL(rootUrl))
                } else {
                    webView.loadHTMLString(doc.html, baseURL = NSURL.URLWithString("onvo-game://sandbox/"))
                }
            } else {
                webView.loadHTMLString(doc.html, baseURL = NSURL.URLWithString("onvo-game://sandbox/"))
            }
        }
    }

    override fun unload() {
        connection?.close()
        connection = null
        pendingAck?.cancel()
        pendingAck = null
        document?.close()
        document = null
        webView.stopLoading()
        webView.loadHTMLString("", baseURL = null)
    }

    override fun tearDown() {
        onStop = null
        unload()
        webView.configuration.userContentController.removeScriptMessageHandlerForName(BRIDGE_HANDLER)
        webView.navigationDelegate = null
    }

    private companion object {
        const val BRIDGE_HANDLER = "onvo"
        const val RELAY_AND_ACTIVITY_SCRIPT =
            """(() => {
              const handler = webkit.messageHandlers.onvo;
              if (!handler) return;
              const native = handler.postMessage.bind(handler);
              const { stringify, parse } = JSON;
              const now = performance.now.bind(performance);
              let post, touched = -Infinity, lastInput = -Infinity;
              for (const type of ['pointerup', 'touchend', 'keydown']) {
                addEventListener(type, (e) => { if (e.isTrusted) touched = now(); }, { capture: true, passive: true });
              }
              for (const type of ['pointerdown', 'pointermove', 'keydown']) {
                addEventListener(type, (e) => {
                  if (!e.isTrusted || now() - lastInput < 1000) return;
                  lastInput = now();
                  native('i');
                }, { capture: true, passive: true });
              }
              addEventListener('click', (e) => e.composedPath()[0]?.type === 'file' && e.preventDefault(), true);
              function receive({ data }) {
                let text;
                try { text = stringify(data); } catch { return; }
                if (typeof text !== 'string' || text.length > 262144) return;
                native((now() - touched < 2000 ? 'm1' : 'm0') + text);
                const t = data && data.type;
                if (t === 'room' || t === 'chat' || t === 'profile') touched = -Infinity;
              }
              window.__onvoPush = (batch) => {
                try { for (const msg of parse(batch)) if (post) post(msg); } finally { native('a'); }
              };
              addEventListener('load', function connect(e) {
                if (!e.isTrusted) return;
                removeEventListener('load', connect);
                const channel = new MessageChannel();
                post = channel.port1.postMessage.bind(channel.port1);
                channel.port1.onmessage = receive;
                postMessage('onvo:init', '*', [channel.port2]);
                native('c');
              });
            })();"""
        // Block ALL external network requests while permitting ONLY local unpacked files served by our WKURLSchemeHandler.
        const val BLOCK_EXTERNAL_NETWORK_RULES =
            """[{"trigger":{"url-filter":".*","resource-type":["document","image","style-sheet","script","font","raw","svg-document","media","popup","ping","fetch","websocket"]},"action":{"type":"block"}},{"trigger":{"url-filter":"^onvo-game://sandbox/.*"},"action":{"type":"ignore-previous-rules"}}]"""

        fun bytesToNSData(bytes: ByteArray): NSData =
            bytes.usePinned { pinned ->
                NSData.create(
                    bytes = if (bytes.isEmpty()) null else pinned.addressOf(0),
                    length = bytes.size.toULong(),
                )
            }
    }
}

@Composable
actual fun GameHostView(
    host: GameHost,
    modifier: Modifier,
) {
    val iosHost = host as? IosWebGameHost
    if (iosHost != null) {
        UIKitView(
            factory = { iosHost.webView },
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(modifier.fillMaxSize().background(Color.Black))
    }
}
