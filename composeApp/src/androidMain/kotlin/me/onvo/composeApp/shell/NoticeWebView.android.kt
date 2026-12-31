package me.onvo.composeApp.shell

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.net.OnvoHosts
import org.koin.compose.koinInject

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun NoticeWebView(
    url: String,
    config: PageBridgeConfig,
    commands: SharedFlow<PageBridgeCommand>,
    onEvent: (PageBridgeEvent) -> Unit,
    modifier: Modifier,
) {
    val emit by rememberUpdatedState(onEvent)
    val links by rememberUpdatedState(LocalUriHandler.current)
    val hosts = koinInject<OnvoHosts>()
    val script = remember(config) { buildPageBridgeScript(config, platform = "android", isIos = false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(commands, webViewRef) {
        val view = webViewRef ?: return@LaunchedEffect
        commands.collect { cmd ->
            when (cmd) {
                PageBridgeCommand.NotifyShown -> view.evaluateJavascript("window.__onvoShown && window.__onvoShown();", null)
                is PageBridgeCommand.ResolveNotifications -> {
                    val safeId = cmd.callbackId.replace("'", "")
                    view.evaluateJavascript("window.__onvoResolve && window.__onvoResolve('$safeId', ${cmd.granted});", null)
                }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            try {
                WebView(context).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptThirdPartyCookies(this, false)
                    }
                    addJavascriptInterface(
                        NoticeNativeBridge { raw ->
                            post { parseBridgeJson(raw)?.let(emit) }
                        },
                        "__onvoNative",
                    )
                    webViewClient =
                        object : WebViewClient() {
                            private var hadMainFailure = false

                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val uri = request.url
                                val address = uri.toString()
                                val scheme = uri.scheme?.lowercase()
                                val isOnvoSite = hosts.isSite(address)
                                if (!request.isForMainFrame) return !isOnvoSite
                                if (request.isRedirect) return !isOnvoSite
                                if (address.startsWith("onvo://")) {
                                    emit(PageBridgeEvent.Open(address))
                                    return true
                                }
                                if (request.hasGesture() && (scheme == "https" || scheme == "http")) {
                                    links.openUri(address)
                                }
                                return true
                            }

                            override fun onReceivedHttpError(
                                view: WebView,
                                request: WebResourceRequest,
                                errorResponse: WebResourceResponse,
                            ) {
                                if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                                    hadMainFailure = true
                                    emit(PageBridgeEvent.Failed)
                                }
                            }

                            override fun onReceivedError(
                                view: WebView,
                                request: WebResourceRequest,
                                error: WebResourceError,
                            ) {
                                if (request.isForMainFrame) {
                                    hadMainFailure = true
                                    emit(PageBridgeEvent.Failed)
                                }
                            }

                            override fun onPageFinished(
                                view: WebView,
                                finishedUrl: String?,
                            ) {
                                if (hadMainFailure) return
                                view.evaluateJavascript(script, null)
                                emit(PageBridgeEvent.Loaded)
                            }

                            override fun onRenderProcessGone(
                                view: WebView,
                                detail: RenderProcessGoneDetail,
                            ): Boolean {
                                view.removeJavascriptInterface("__onvoNative")
                                (view.parent as? ViewGroup)?.removeView(view)
                                runCatching { view.destroy() }
                                emit(PageBridgeEvent.Failed)
                                return true
                            }
                        }
                    if (hosts.isSite(url)) {
                        loadUrl(url, mapOf("Accept-Language" to config.language))
                    } else {
                        post { emit(PageBridgeEvent.Failed) }
                    }
                    webViewRef = this
                }
            } catch (_: RuntimeException) {
                View(context).also { it.post { emit(PageBridgeEvent.Failed) } }
            }
        },
        onRelease = { view ->
            if (view is WebView) {
                if (webViewRef === view) webViewRef = null
                view.removeJavascriptInterface("__onvoNative")
                view.stopLoading()
                view.destroy()
            }
        },
    )
}

private class NoticeNativeBridge(
    private val onMessage: (String) -> Unit,
) {
    @JavascriptInterface
    fun post(json: String) = onMessage(json)
}

private fun parseBridgeJson(raw: String): PageBridgeEvent? {
    val obj = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
    return when (obj["type"]?.jsonPrimitive?.content) {
        "close" -> PageBridgeEvent.Close
        "showClose" -> PageBridgeEvent.ShowClose
        "hideClose" -> PageBridgeEvent.HideClose
        "open" -> obj["url"]?.jsonPrimitive?.content?.let(PageBridgeEvent::Open)
        "haptic" -> PageBridgeEvent.HapticKind(obj["kind"]?.jsonPrimitive?.content ?: "tap")
        "height" -> obj["value"]?.jsonPrimitive?.floatOrNull?.let(PageBridgeEvent::ContentHeight)
        "notifications" -> obj["id"]?.jsonPrimitive?.content?.let(PageBridgeEvent::RequestNotifications)
        else -> null
    }
}
