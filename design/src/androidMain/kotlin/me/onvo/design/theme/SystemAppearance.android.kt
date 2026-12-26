package me.onvo.design.theme

import android.app.UiModeManager
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberSystemAppearance(): SystemAppearance {
    val context = LocalContext.current.applicationContext
    return SystemAppearance(
        isDark = isSystemInDarkTheme(),
        highContrast = Build.VERSION.SDK_INT >= 34 && rememberHighContrast(context),
        reduceMotion = rememberReduceMotion(context),
    )
}

/** "Remove animations" in the accessibility settings sets the scale of all animators to zero. */
@Composable
private fun rememberReduceMotion(context: Context): Boolean {
    fun read() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var isReduced by remember(context) { mutableStateOf(read()) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    isReduced = read()
                }
            }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        isReduced = read()
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return isReduced
}

/** The contrast slider goes from -1 to 1. "Medium" is 0.5. */
@RequiresApi(34)
@Composable
private fun rememberHighContrast(context: Context): Boolean {
    val manager = remember(context) { context.getSystemService(UiModeManager::class.java) } ?: return false
    var contrast by remember(manager) { mutableStateOf(manager.contrast) }
    DisposableEffect(manager) {
        val listener = UiModeManager.ContrastChangeListener { contrast = it }
        manager.addContrastChangeListener(context.mainExecutor, listener)
        contrast = manager.contrast
        onDispose { manager.removeContrastChangeListener(listener) }
    }
    return contrast >= 0.5f
}

@Composable
internal actual fun ShareThemeChoice(choice: ThemeChoice) {
    if (Build.VERSION.SDK_INT < 31) return
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context, choice) {
        context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
            when (choice) {
                ThemeChoice.System -> UiModeManager.MODE_NIGHT_AUTO
                ThemeChoice.Light -> UiModeManager.MODE_NIGHT_NO
                ThemeChoice.Dark -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }
}
