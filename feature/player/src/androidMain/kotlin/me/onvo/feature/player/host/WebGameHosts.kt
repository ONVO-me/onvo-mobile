package me.onvo.feature.player.host

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import me.onvo.play.session.GameSession

/** Runs games in the web view of the system. */
class WebGameHosts(
    private val context: Context,
) : GameHostFactory {
    private val app = context.applicationContext
    private val scriptsScheduled = AtomicBoolean(false)
    private val chromiumScheduled = AtomicBoolean(false)
    private val chromiumWarmed = AtomicBoolean(false)
    private val warmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun create(session: GameSession): GameHost {
        warmUpChromiumNow()
        return WebGameHost(app, session)
    }

    /**
     * Preloads static JS bridge scripts on [Dispatchers.IO] and schedules Chromium WebView
     * provider + renderer warm-up after a short settle delay on main-thread idle time so entering
     * and scrolling the Games Store never stalls on Chromium provider initialization.
     */
    override fun warmUp() {
        if (scriptsScheduled.compareAndSet(false, true)) {
            warmScope.launch { runCatching { GameScripts.preload(app) } }
        }
        if (!chromiumScheduled.compareAndSet(false, true)) return
        val mainLooper = Looper.getMainLooper()
        Handler(mainLooper).postDelayed(
            {
                Looper.myQueue().addIdleHandler {
                    warmUpChromiumNow()
                    false
                }
            },
            SETTLE_WARMUP_DELAY_MS,
        )
    }

    private companion object {
        const val SETTLE_WARMUP_DELAY_MS = 1_800L
    }

    private fun warmUpChromiumNow() {
        if (!chromiumWarmed.compareAndSet(false, true)) return
        try {
            val isDebuggable = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            GameChromeClient.isLogging = isDebuggable
            if (isDebuggable) WebView.setWebContentsDebuggingEnabled(true)
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
            val profile = ProfileStore.getInstance().getOrCreateProfile(GameWebView.PROFILE)
            profile.cookieManager.setAcceptCookie(false)
            // The sandbox gives games no storage at all. This is for what an older version may have left.
            profile.webStorage.deleteAllData()
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WARM_UP_RENDERER_PROCESS)) profile.warmUpRendererProcess()
        } catch (_: RuntimeException) {
            // The web view is missing or being updated. Showing the page finds out and says so.
        }
    }
}
