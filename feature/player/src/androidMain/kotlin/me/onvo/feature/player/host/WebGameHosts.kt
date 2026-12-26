package me.onvo.feature.player.host

import android.content.Context
import android.content.pm.ApplicationInfo
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import me.onvo.play.session.GameSession

/** Runs games in the web view of the system. */
class WebGameHosts(
    private val context: Context,
) : GameHostFactory {
    private var isWarm = false

    override fun create(session: GameSession): GameHost = WebGameHost(context, session)

    /** Loading the web view into the process takes most of the time before the first game. */
    override fun warmUp() {
        if (isWarm) return
        isWarm = true
        try {
            val isDebuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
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
