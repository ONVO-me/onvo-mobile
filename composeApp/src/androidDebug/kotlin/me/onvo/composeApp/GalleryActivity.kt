package me.onvo.composeApp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import me.onvo.design.gallery.GalleryScreen
import me.onvo.design.gallery.galleryPages
import me.onvo.design.theme.OnvoAppTheme
import me.onvo.design.theme.ThemeChoice

/** Shows the design system on a device. Only debug builds have it; the manifest beside it shows how to start it. */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val theme =
            when (intent.getStringExtra("theme")) {
                "light" -> ThemeChoice.Light
                "dark" -> ThemeChoice.Dark
                else -> ThemeChoice.System
            }
        val language = if (intent.getStringExtra("language") == "ar") "ar" else "en"
        val page = intent.getStringExtra("page") ?: galleryPages.first().title
        setContent { OnvoAppTheme(theme, language) { GalleryScreen(start = page) } }
    }
}
