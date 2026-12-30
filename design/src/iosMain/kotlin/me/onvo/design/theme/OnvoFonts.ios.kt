@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.design.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font as PlatformFont
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import me.onvo.core.text.AppLocale
import me.onvo.design.resources.Res
import me.onvo.design.resources.arabic
import me.onvo.design.resources.gellix_bold
import me.onvo.design.resources.gellix_extrabold
import me.onvo.design.resources.gellix_medium
import me.onvo.design.resources.gellix_regular
import me.onvo.design.resources.gellix_semibold
import org.jetbrains.compose.resources.Font
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSLock
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

/**
 * Process-level iOS font cache backed directly by `NSBundle.mainBundle` font files.
 *
 * Eliminates Compose Multiplatform's uncached `org.jetbrains.compose.resources.Font(...)`
 * coroutine + Skia `Typeface` re-decoding on every `OnvoTheme` recomposition, language toggle,
 * or theme switch (which previously spawned +14 Dispatchers.IO worker threads and +70 MB RSS).
 */
private object IosFontCache {
    private val lock = NSLock()
    private var fontDirResolved = false
    private var fontDir: String? = null
    private var arabicFamily: FontFamily? = null
    private var gellixFamily: FontFamily? = null

    fun arabic(): FontFamily? {
        lock.lock()
        arabicFamily?.let {
            lock.unlock()
            return it
        }
        lock.unlock()

        val bytes = readFontBytes("arabic.ttf") ?: return null
        val created = FontFamily(PlatformFont("onvo_arabic", bytes, FontWeight.Normal))

        lock.lock()
        val winner = arabicFamily ?: created.also { arabicFamily = it }
        lock.unlock()
        return winner
    }

    fun gellix(): FontFamily? {
        lock.lock()
        gellixFamily?.let {
            lock.unlock()
            return it
        }
        lock.unlock()

        val specs =
            listOf(
                Triple("onvo_gellix_regular", "gellix_regular.ttf", FontWeight.Normal),
                Triple("onvo_gellix_medium", "gellix_medium.ttf", FontWeight.Medium),
                Triple("onvo_gellix_semibold", "gellix_semibold.ttf", FontWeight.SemiBold),
                Triple("onvo_gellix_bold", "gellix_bold.ttf", FontWeight.Bold),
                Triple("onvo_gellix_extrabold", "gellix_extrabold.ttf", FontWeight.ExtraBold),
            )
        val fonts =
            specs.map { (id, file, weight) ->
                val bytes = readFontBytes(file) ?: return null
                PlatformFont(id, bytes, weight)
            }
        val created = FontFamily(fonts)

        lock.lock()
        val winner = gellixFamily ?: created.also { gellixFamily = it }
        lock.unlock()
        return winner
    }

    private fun resolveFontDir(): String? {
        lock.lock()
        if (fontDirResolved) {
            val cached = fontDir
            lock.unlock()
            return cached
        }
        lock.unlock()

        val root = NSBundle.mainBundle.resourcePath.orEmpty()
        val fm = NSFileManager.defaultManager
        val candidates =
            listOf(
                "$root/compose-resources/composeResources/me.onvo.design.resources/font",
                "$root/composeResources/me.onvo.design.resources/font",
                "$root/compose-resources/font",
                "$root/font",
            )
        val found =
            candidates.firstOrNull { fm.fileExistsAtPath("$it/gellix_regular.ttf") }
                ?: discoverFontDir(root)

        lock.lock()
        fontDir = found
        fontDirResolved = true
        lock.unlock()
        return found
    }

    private fun discoverFontDir(root: String): String? {
        if (root.isEmpty()) return null
        val enumerator = NSFileManager.defaultManager.enumeratorAtPath(root) ?: return null
        while (true) {
            val entry = enumerator.nextObject() as? String ?: break
            if (entry.endsWith("/gellix_regular.ttf") || entry == "gellix_regular.ttf") {
                val relDir = entry.substringBeforeLast('/', "")
                return if (relDir.isEmpty()) root else "$root/$relDir"
            }
        }
        return null
    }

    private fun readFontBytes(fileName: String): ByteArray? {
        val dir = resolveFontDir() ?: return null
        val data = NSData.dataWithContentsOfFile("$dir/$fileName") ?: return null
        val len = data.length.toInt()
        if (len <= 0) return null
        val out = ByteArray(len)
        out.usePinned { pinned -> memcpy(pinned.addressOf(0), data.bytes, data.length) }
        return out
    }
}

/** Pre-warms the active iOS font family off the main thread during app launch. */
fun preloadOnvoFontsIos(language: String) {
    when {
        AppLocale.usesArabicFont(language) -> IosFontCache.arabic()
        !AppLocale.hasOnvoLetters(language) -> Unit
        else -> IosFontCache.gellix()
    }
}

@Composable
internal actual fun rememberOnvoFamily(language: String): FontFamily = when {
    AppLocale.usesArabicFont(language) -> {
        IosFontCache.arabic() ?: run {
            val arabic = Font(Res.font.arabic)
            remember(arabic) { FontFamily(arabic) }
        }
    }
    !AppLocale.hasOnvoLetters(language) -> FontFamily.Default
    else -> {
        IosFontCache.gellix() ?: run {
            val regular = Font(Res.font.gellix_regular, FontWeight.Normal)
            val medium = Font(Res.font.gellix_medium, FontWeight.Medium)
            val semibold = Font(Res.font.gellix_semibold, FontWeight.SemiBold)
            val bold = Font(Res.font.gellix_bold, FontWeight.Bold)
            val extrabold = Font(Res.font.gellix_extrabold, FontWeight.ExtraBold)
            remember(regular, medium, semibold, bold, extrabold) {
                FontFamily(regular, medium, semibold, bold, extrabold)
            }
        }
    }
}
