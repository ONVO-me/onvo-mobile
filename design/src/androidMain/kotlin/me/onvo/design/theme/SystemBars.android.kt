package me.onvo.design.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import java.util.WeakHashMap

@Composable
actual fun SystemBars(isDark: Boolean) {
    val view = LocalView.current
    val window = remember(view) { (view.parent as? DialogWindowProvider)?.window ?: view.context.activity()?.window } ?: return
    val claim = remember(window) { BarsClaim(isDark) }
    DisposableEffect(window, claim) {
        val bars = windows.getOrPut(window) { WindowBars() }
        bars.claims.add(claim)
        bars.apply(window)
        onDispose {
            bars.claims.remove(claim)
            bars.apply(window)
        }
    }
    SideEffect {
        if (claim.isDark != isDark) {
            claim.isDark = isDark
            windows[window]?.apply(window)
        }
    }
}

private class BarsClaim(
    var isDark: Boolean,
)

private val windows = WeakHashMap<Window, WindowBars>()

private class WindowBars {
    val claims = mutableListOf<BarsClaim>()

    fun apply(window: Window) {
        val isDark = claims.lastOrNull()?.isDark ?: return
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
        // Without dark navigation icons (before Android 8) a white bar would hide them.
        if (Build.VERSION.SDK_INT < 26) {
            @Suppress("DEPRECATION")
            window.navigationBarColor = if (isDark) android.graphics.Color.TRANSPARENT else 0x66000000
        }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
