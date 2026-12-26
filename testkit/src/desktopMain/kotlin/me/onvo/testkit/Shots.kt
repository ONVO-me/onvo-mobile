package me.onvo.testkit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.jetbrains.skia.EncodedImageFormat

/** How a picture is taken. The default is a tall phone. */
data class ShotSpec(
    val width: Int = 412,
    val height: Int = 915,
    val density: Float = 2f,
    val isDark: Boolean = true,
    val language: String = "en",
    val fontScale: Float = 1f,
) {
    internal val suffix: String
        get() =
            buildString {
                append(if (isDark) "dark" else "light").append('-').append(language)
                if (width != 412) append("-w").append(width)
                if (fontScale != 1f) append("-x").append(fontScale)
            }
}

/** Dark and light in English, and dark in Arabic. */
val standardShots = listOf(ShotSpec(), ShotSpec(isDark = false), ShotSpec(language = "ar"))

/** The smallest phone with the largest text, a phone on its side and a tablet. */
val extremeShots =
    listOf(
        ShotSpec(width = 320, height = 640, fontScale = 2f),
        ShotSpec(width = 320, height = 640, fontScale = 2f, isDark = false, language = "ar"),
        ShotSpec(width = 915, height = 412),
        ShotSpec(width = 1280, height = 800, density = 1.5f, isDark = false),
    )

/**
 * Draws [content] without a window and writes `build/shots/<name>-<theme>-<language>.png` in the
 * module under test, with the width or font scale in the name when they are not the usual ones.
 * The [theme] wraps the content, so that this module does not need the design system: pass
 * `{ spec, content -> OnvoTheme(spec.isDark, spec.language) { content() } }`.
 *
 * Time is virtual: [settleMillis] pass for animations, `delay()` and view models without a real
 * wait. Pictures from the network are replaced, see [SampleImages].
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun shoot(
    name: String,
    specs: List<ShotSpec> = standardShots,
    settleMillis: Long = 1_500,
    theme: @Composable (ShotSpec, @Composable () -> Unit) -> Unit,
    content: @Composable () -> Unit,
): List<File> {
    SampleImages.install()
    return specs.map { spec ->
        val scheduler = TestCoroutineScheduler()
        val dispatcher = UnconfinedTestDispatcher(scheduler)
        Dispatchers.setMain(dispatcher)
        val owner = ShotOwner()
        val scene =
            ImageComposeScene(
                width = (spec.width * spec.density).toInt(),
                height = (spec.height * spec.density).toInt(),
                density = Density(spec.density, spec.fontScale),
                coroutineContext = dispatcher,
            ) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    theme(spec) { Box(Modifier.fillMaxSize()) { content() } }
                }
            }
        try {
            var now = 0L
            while (now < settleMillis) {
                scene.render(now * NANOS)
                // Work on other threads, such as reading a font or a string file, gets a moment.
                Thread.sleep(4)
                scheduler.advanceTimeBy(FRAME)
                scheduler.runCurrent()
                now += FRAME
            }
            val image = scene.render(now * NANOS)
            val file = File("build/shots/$name-${spec.suffix}.png")
            file.parentFile.mkdirs()
            file.writeBytes(checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
            file
        } finally {
            scene.close()
            owner.viewModelStore.clear()
            Dispatchers.resetMain()
        }
    }
}

private const val FRAME = 60L
private const val NANOS = 1_000_000L

/** What an activity gives to its content. */
private class ShotOwner :
    LifecycleOwner,
    ViewModelStoreOwner {
    override val lifecycle: Lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    override val viewModelStore = ViewModelStore()
}
