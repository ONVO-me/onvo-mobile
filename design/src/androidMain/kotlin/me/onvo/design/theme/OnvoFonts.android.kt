package me.onvo.design.theme

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily as NativeFamily
import android.graphics.fonts.FontStyle as NativeStyle
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import me.onvo.design.resources.Res

@Composable
internal actual fun rememberOnvoFamily(language: String): FontFamily {
    val assets = LocalContext.current.applicationContext.assets
    // From Android 10 on one family serves both languages.
    val leadsWithArabic = Build.VERSION.SDK_INT < 29 && language == "ar"
    return remember(assets, leadsWithArabic) { onvoFamily(leadsWithArabic) }
}

private val gellix =
    mapOf(
        400 to "gellix_regular.ttf",
        500 to "gellix_medium.ttf",
        600 to "gellix_semibold.ttf",
        700 to "gellix_bold.ttf",
        800 to "gellix_extrabold.ttf",
    )
private const val ARABIC = "arabic.ttf"

private fun onvoFamily(leadsWithArabic: Boolean) = FontFamily(
    if (leadsWithArabic) {
        listOf(BundledFont(400, ARABIC))
    } else {
        gellix.map { (weight, file) -> BundledFont(weight, file) }
    },
)

private class BundledFont(
    val number: Int,
    val file: String,
) : AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
    override val weight = FontWeight(number)
    override val style = FontStyle.Normal

    override fun equals(other: Any?) = other is BundledFont && other.number == number && other.file == file

    override fun hashCode() = file.hashCode()
}

private object Loader : AndroidFont.TypefaceLoader {
    private val loaded = HashMap<String, Typeface?>()

    override fun loadBlocking(
        context: Context,
        font: AndroidFont,
    ): Typeface? {
        val bundled = font as? BundledFont ?: return null
        return synchronized(loaded) {
            loaded.getOrPut(bundled.file) {
                val assets = context.applicationContext.assets
                if (Build.VERSION.SDK_INT >= 29) {
                    joined(assets, bundled)
                } else {
                    // The system adds its own Arabic letters.
                    Typeface.createFromAsset(assets, path(bundled.file))
                }
            }
        }
    }

    override suspend fun awaitLoad(
        context: Context,
        font: AndroidFont,
    ): Typeface? = loadBlocking(context, font)

    @RequiresApi(29)
    private fun joined(
        assets: AssetManager,
        font: BundledFont,
    ): Typeface {
        fun family(
            file: String,
            weight: Int,
        ) = NativeFamily.Builder(Font.Builder(assets, path(file)).setWeight(weight).build()).build()
        return Typeface
            .CustomFallbackBuilder(family(font.file, font.number))
            .addCustomFallback(family(ARABIC, 400))
            // Only the regular Arabic weight exists. With the style the system thickens it for titles.
            .setStyle(NativeStyle(font.number, NativeStyle.FONT_SLANT_UPRIGHT))
            .setSystemFallback("sans-serif")
            .build()
    }

    /** Where Compose resources lie in the APK. */
    private fun path(file: String) = Res.getUri("font/$file").removePrefix("file:///android_asset/")
}
