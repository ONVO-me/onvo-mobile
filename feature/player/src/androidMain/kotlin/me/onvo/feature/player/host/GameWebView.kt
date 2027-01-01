package me.onvo.feature.player.host

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * A web view that behaves like a game surface instead of a document.
 *
 * It outlives activities, so its context is one that can change: menus and dialogs of the page
 * need the activity it is shown in.
 */
@SuppressLint("ViewConstructor")
internal class GameWebView(
    private val wrapper: MutableContextWrapper,
) : WebView(wrapper) {
    /** Touches and keys go to the game only while it is in front. */
    var isInteractive = false
        set(value) {
            field = value
            isFocusable = value
            isFocusableInTouchMode = value
            keepScreenOn = value
            importantForAccessibility =
                if (value) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (!value) clearFocus()
        }

    /** The view is leaving its window, together with an activity or without. */
    var onDetached: () -> Unit = {}

    /** `SystemClock.uptimeMillis` of the last real touch or key. A page can not make these up. */
    private var touchedAt = Long.MIN_VALUE / 2

    val idleMs: Long get() = SystemClock.uptimeMillis() - touchedAt
    val wasJustTouched: Boolean get() = idleMs < TOUCH_LASTS

    init {
        // Its own store, so that a game and the other pages of the app can never meet. It has to
        // be chosen before anything else is done with the view.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) WebViewCompat.setProfile(this, PROFILE)
        setUp()
        configure(settings)
    }

    private fun setUp() {
        setBackgroundColor(Color.BLACK)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        // An HTML export may be taller than the screen, so it can scroll, but never pull or glow.
        overScrollMode = OVER_SCROLL_NEVER
        // A long press on a picture stays a long press for the game.
        isLongClickable = false
        isHapticFeedbackEnabled = false
        setOnLongClickListener { true }
        setDownloadListener { _, _, _, _, _ -> }
        if (Build.VERSION.SDK_INT >= 26) {
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            defaultFocusHighlightEnabled = false
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(settings: WebSettings) {
        settings.javaScriptEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        // Nothing of this device, of the app or of the last session is there for a game.
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false
        settings.setGeolocationEnabled(false)
        settings.domStorageEnabled = false
        // Allow Chromium V8 script bytecode and WebGL shader caching inside the isolated
        // `onvo-games` profile (GameServer intercepts 100% of requests; zero network access).
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        // The page decides about its size with one CSS pixel per dp, whatever text size the phone has.
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = false
        settings.textZoom = 100
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        // The page has a made-up address. There is nothing to look up for it.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(settings, false)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
        }
    }

    fun setHostContext(context: Context) {
        wrapper.baseContext = context
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        onDetached()
    }

    // Input

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isInteractive) return false
        // Everything around the game that listens for swipes keeps out of a touch that began in it.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        touchedAt = SystemClock.uptimeMillis()
        return super.onTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!isInteractive) return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        touchedAt = SystemClock.uptimeMillis()
        // A button that nobody took would come back as the back key, and B is no way out of a game.
        return super.dispatchKeyEvent(event) || KeyEvent.isGamepadButton(event.keyCode)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs)
        // In landscape the keyboard would otherwise cover the game with a text field of its own.
        outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        return connection
    }

    /**
     * Games receive the covered parts as numbers. The page's own `env(safe-area-inset-*)` is zero,
     * as in the browser player, so nothing is counted twice.
     */
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets = insets

    override fun overScrollBy(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
        maxOverScrollX: Int,
        maxOverScrollY: Int,
        isTouchEvent: Boolean,
    ): Boolean = super.overScrollBy(deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY, 0, 0, isTouchEvent)

    companion object {
        const val PROFILE = "onvo-games"
        private const val TOUCH_LASTS = 2_000L
    }
}
