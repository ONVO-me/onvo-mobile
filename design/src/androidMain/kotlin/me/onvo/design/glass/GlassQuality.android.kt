package me.onvo.design.glass

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun systemGlassQuality(): GlassQuality = GlassConditions.of(LocalContext.current).quality

internal actual fun DrawScope.canDrawEffects(): Boolean = drawContext.canvas.nativeCanvas.isHardwareAccelerated

/** Watches battery saver and the contrast settings for as long as the process lives, once for the whole app. */
private class GlassConditions(
    private val context: Context,
) {
    var quality by mutableStateOf(read())
        private set

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) watch()
    }

    private fun watch() {
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    quality = read()
                }
            },
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
        )
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    quality = read()
                }
            }
        context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(HIGH_CONTRAST_TEXT), false, observer)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context
                .getSystemService(UiModeManager::class.java)
                ?.addContrastChangeListener(context.mainExecutor) { quality = read() }
        }
    }

    private fun read(): GlassQuality {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return GlassQuality.Solid
        val isWeak = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        val isSaving = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        val wantsContrast =
            Settings.Secure.getInt(context.contentResolver, HIGH_CONTRAST_TEXT, 0) == 1 ||
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                (context.getSystemService(UiModeManager::class.java)?.contrast ?: 0f) >= STRONG_CONTRAST
        return when {
            isWeak || isSaving || wantsContrast || isSoftwareEmulator() -> GlassQuality.Solid
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassQuality.Lens
            else -> GlassQuality.Blur
        }
    }

    private fun isSoftwareEmulator(): Boolean {
        val hw = Build.HARDWARE.lowercase()
        val product = Build.PRODUCT.lowercase()
        return "ranchu" in hw || "goldfish" in hw || "sdk_gphone" in product
    }

    companion object {
        /** The key of Settings.Secure behind "High contrast text", which has no public name. */
        private const val HIGH_CONTRAST_TEXT = "high_text_contrast_enabled"
        private const val STRONG_CONTRAST = 0.5f

        private var shared: GlassConditions? = null

        /** Called while composing, so always on the main thread. */
        fun of(context: Context): GlassConditions = shared ?: GlassConditions(context.applicationContext ?: context).also { shared = it }
    }
}
