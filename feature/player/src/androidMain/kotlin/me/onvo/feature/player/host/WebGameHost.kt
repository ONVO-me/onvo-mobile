package me.onvo.feature.player.host

import android.content.Context
import android.content.MutableContextWrapper
import android.os.Build
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewRenderProcess
import androidx.webkit.WebViewRenderProcessClient
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import me.onvo.play.bundles.GamePage
import me.onvo.play.session.GameSession
import me.onvo.play.session.PageConnection
import me.onvo.play.session.connect

/**
 * The web view with the plain game in it. It lives outside of the composition: [GameHostView]
 * shows it, but does not own it, so it survives minimizing and a new activity.
 *
 * Every page gets a web view of its own. A game caught in an endless loop would ignore a
 * navigation, also one to its own successor.
 */
internal class WebGameHost(
    context: Context,
    private val session: GameSession,
) : GameHost {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** One document in its view. */
    private inner class Page(
        val document: PageDocument,
        val webView: GameWebView,
        val isRetry: Boolean,
    ) {
        private val name = "onvo" + UUID.randomUUID().toString().filter { it != '-' }
        private val scripts = GameScripts(app, name)
        val bridge = GameBridge(webView, name, ::connected)
        val startedAt = System.nanoTime()
        var connection: PageConnection? = null
        var isUnresponsive = false

        fun load() {
            // Where that is not possible, it runs only in the page itself, and not in its frames.
            val hasDocumentStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            if (hasDocumentStart) WebViewCompat.addDocumentStartJavaScript(webView, scripts.page, setOf("*"))
            bridge.install()
            val inline = if (hasDocumentStart) scripts.relay else scripts.page + ";" + scripts.relay
            val server = GameServer(document.page, inline) { webView.post { stopped(this) } }
            webView.webViewClient = GameWebClient(server, onStop = { stopped(this) }, onRendererGone = { rendererGone(this) })
            webView.webChromeClient = GameChromeClient
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_VIEW_RENDERER_CLIENT_BASIC_USAGE)) {
                WebViewCompat.setWebViewRenderProcessClient(webView, Patience(this))
            }
            webView.loadUrl(GamePage.address)
        }

        private fun connected() {
            if (page !== this || connection != null) return
            connection = session.connect(bridge)
        }

        /** The renderer is stuck in the code of the game, so it would not even end by itself. */
        val isStuck: Boolean
            get() {
                val now = System.nanoTime()
                val since = bridge.waitingSince ?: startedAt.takeIf { connection == null }
                return isUnresponsive || (since != null && now - since > PATIENCE)
            }
    }

    /** The system notices when a page takes no input any more. */
    private class Patience(
        private val page: Page,
    ) : WebViewRenderProcessClient() {
        override fun onRenderProcessUnresponsive(
            view: WebView,
            renderer: WebViewRenderProcess?,
        ) {
            page.isUnresponsive = true
        }

        override fun onRenderProcessResponsive(
            view: WebView,
            renderer: WebViewRenderProcess?,
        ) {
            page.isUnresponsive = false
        }
    }

    private var page: Page? = null
    private var stage: GameStageView? = null
    private var placing: Job? = null
    private var isSuspended = false
    private var isTornDown = false
    private val place: () -> Unit = ::place

    /** For the keyboard: only a game that has the focus makes room for it. */
    val isInteractive: StateFlow<Boolean> get() = interactive
    private val interactive = MutableStateFlow(false)

    override var onStop: (() -> Unit)? = null
    override val hasPage: Boolean get() = page != null
    override val idleMs: Long? get() = page?.webView?.idleMs

    override var presence: GameHost.Presence = GameHost.Presence.Covered
        set(value) {
            if (field == value) return
            field = value
            presenceChanged()
        }

    override var isAsleep: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            presenceChanged()
        }

    init {
        GameParking.observe(place)
    }

    // Page

    override fun load(document: GameDocument) {
        unload()
        show(document as PageDocument, isRetry = false)
    }

    private fun show(
        document: PageDocument,
        isRetry: Boolean,
    ) {
        val webView =
            try {
                GameWebView(MutableContextWrapper(app))
            } catch (_: RuntimeException) {
                // Without the system's web view, or while it is being updated.
                document.close()
                return later { onStop?.invoke() }
            }
        val page = Page(document, webView, isRetry)
        this.page = page
        webView.onDetached = { later { if (this.page === page) place() } }
        presenceChanged()
        page.load()
    }

    override fun unload() {
        val page = page ?: return
        this.page = null
        page.end()
        page.document.close()
    }

    private fun Page.end() {
        connection?.close()
        bridge.close()
        // A stuck page would keep its process, and the next page of a game would wait for it.
        if (isStuck) terminate(webView)
        webView.onDetached = {}
        webView.isInteractive = false
        webView.onPause()
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.setHostContext(app)
        // This may run inside of a call from the view itself. It goes when that is over.
        later {
            webView.webChromeClient = null
            webView.destroy()
        }
    }

    private fun terminate(webView: WebView) {
        val canTerminate =
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_VIEW_RENDERER_TERMINATE) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.GET_WEB_VIEW_RENDERER)
        if (canTerminate) WebViewCompat.getWebViewRenderProcess(webView)?.terminate()
    }

    private fun stopped(page: Page) {
        if (this.page !== page) return
        unload()
        onStop?.invoke()
    }

    /** A crash of the game, or the system needed the memory. */
    private fun rendererGone(page: Page) {
        if (this.page !== page) return
        // Before the game has started nobody can blame it. One more try is quicker than a question.
        if (page.connection != null || page.isRetry || page.isUnresponsive) return stopped(page)
        this.page = null
        page.end()
        show(page.document, isRetry = true)
    }

    private fun later(action: () -> Unit) {
        android.os.Handler(app.mainLooper).post(action)
    }

    // Presence

    private fun presenceChanged() {
        val isOut = presence == GameHost.Presence.Hidden || presence == GameHost.Presence.Paused
        val sleeps = presence == GameHost.Presence.Paused || isAsleep
        interactive.value = presence == GameHost.Presence.Interactive
        if (sleeps != isSuspended) {
            isSuspended = sleeps
            session.setPageSuspended(sleeps)
        }
        val page = page ?: return
        val webView = page.webView
        page.bridge.takesGestures = presence == GameHost.Presence.Interactive
        webView.isInteractive = presence == GameHost.Presence.Interactive
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(webView, isOut || isAsleep)
        if (sleeps) webView.onPause() else webView.onResume()
        // When memory runs short the system starts with pages that nobody waits for.
        if (Build.VERSION.SDK_INT >= 26) webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, sleeps)
        placing?.cancel()
        placing = null
        if (presence != GameHost.Presence.Paused) return place()
        // The player is still shrinking into the bar. A game that vanished now would show.
        placing =
            scope.launch {
                delay(SHRINKING)
                placing = null
                place()
            }
    }

    // Place on screen

    fun enter(stage: GameStageView) {
        this.stage = stage
        place()
    }

    fun leave(stage: GameStageView) {
        if (this.stage !== stage) return
        this.stage = null
        // The system is still walking through the views it removes.
        later { place() }
    }

    private fun place() {
        val webView = page?.webView ?: return
        val stage = stage
        when {
            isTornDown -> Unit
            presence == GameHost.Presence.Paused && placing == null -> webView.moveTo(null)
            stage != null -> {
                webView.moveTo(stage)
                // Keys and controllers go to the view with the focus.
                if (presence == GameHost.Presence.Interactive && !webView.isFocused) webView.requestFocus()
            }
            presence == GameHost.Presence.Hidden -> webView.moveTo(GameParking.place)
            else -> webView.moveTo(null)
        }
    }

    private fun GameWebView.moveTo(target: ViewGroup?) {
        if (parent === target) return
        (parent as? ViewGroup)?.removeView(this)
        setHostContext(target?.context ?: app)
        // Behind everything else, which matters only for the place behind the app.
        target?.addView(this, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    // End

    override fun tearDown() {
        onStop = null
        unload()
        isTornDown = true
        GameParking.forget(place)
        scope.cancel()
    }

    private companion object {
        val SHRINKING = 600.milliseconds
        val PATIENCE = TimeUnit.SECONDS.toNanos(5)
    }
}
