package me.onvo.feature.player.host

import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Message
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import me.onvo.play.bundles.GamePage

/** Keeps the view on the one page of its game. Everything here is called on the main thread, except the requests. */
internal class GameWebClient(
    private val server: GameServer,
    /** The page is gone or tried to become another one. */
    private val onStop: () -> Unit,
    private val onRendererGone: () -> Unit,
) : WebViewClient() {
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse = server.answer(request)

    /** The first page is loaded by the app and does not ask. All others are ways out. */
    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean = true

    override fun onPageStarted(
        view: WebView,
        url: String,
        favicon: Bitmap?,
    ) = checkAddress(url)

    override fun doUpdateVisitedHistory(
        view: WebView,
        url: String,
        isReload: Boolean,
    ) = checkAddress(url)

    private fun checkAddress(url: String) {
        if (url.substringBefore('#') != GamePage.address) onStop()
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) onStop()
    }

    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) = handler.cancel()

    override fun onReceivedHttpAuthRequest(
        view: WebView,
        handler: HttpAuthHandler,
        host: String,
        realm: String,
    ) = handler.cancel()

    /** Handled, so the app goes on. Android ends an app that does not say so. */
    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        onRendererGone()
        return true
    }
}

/** Refuses everything that would open something of the system. */
internal object GameChromeClient : WebChromeClient() {
    private val noPoster: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }

    override fun onPermissionRequest(request: PermissionRequest) = request.deny()

    override fun onGeolocationPermissionsShowPrompt(
        origin: String,
        callback: GeolocationPermissions.Callback,
    ) = callback.invoke(origin, false, false)

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams,
    ): Boolean {
        filePathCallback.onReceiveValue(null)
        return true
    }

    override fun onCreateWindow(
        view: WebView,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message,
    ): Boolean = false

    override fun onJsAlert(
        view: WebView,
        url: String,
        message: String,
        result: JsResult,
    ): Boolean = refuse(result)

    override fun onJsConfirm(
        view: WebView,
        url: String,
        message: String,
        result: JsResult,
    ): Boolean = refuse(result)

    override fun onJsPrompt(
        view: WebView,
        url: String,
        message: String,
        defaultValue: String?,
        result: JsPromptResult,
    ): Boolean = refuse(result)

    override fun onJsBeforeUnload(
        view: WebView,
        url: String,
        message: String,
        result: JsResult,
    ): Boolean {
        result.confirm()
        return true
    }

    private fun refuse(result: JsResult): Boolean {
        result.cancel()
        return true
    }

    /** The picture of a video that has not started would be a large play button. */
    override fun getDefaultVideoPoster(): Bitmap = noPoster

    /** Whatever a game writes stays out of the log of the phone, except where it is made. */
    override fun onConsoleMessage(message: ConsoleMessage): Boolean = !isLogging

    var isLogging = false
}
