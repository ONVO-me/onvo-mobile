package me.onvo.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.ToastCenter
import me.onvo.design.glass.GlassQuality
import me.onvo.design.glass.LocalGlassQuality
import me.onvo.design.theme.OnvoTheme

/**
 * `adb shell am start -n me.onvo.gallery/.GalleryActivity --es quality Blur --es language ar`
 * shows the glass of an older device, or the Arabic layout.
 */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val quality = intent.getStringExtra("quality")?.let { name -> GlassQuality.entries.firstOrNull { it.name == name } }
        val language = intent.getStringExtra("language") ?: "en"
        setContent {
            val toasts = remember { ToastCenter() }
            OnvoTheme(isSystemInDarkTheme(), language) {
                CompositionLocalProvider(LocalGlassQuality provides quality) {
                    OnvoSheetHost(toasts = toasts) { Gallery() }
                }
            }
        }
    }
}
