package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * The quiet dark color that belongs to a cover: taken from the art, or from the title when there is
 * none. White text and lemon buttons are always readable on it.
 */
@Immutable
data class CoverTone(
    val color: Color,
    val isFromArt: Boolean,
) {
    /** For text on [color]. */
    val onColor: Color get() = Color.White

    companion object {
        /** Deep greens, blues, reds and browns. */
        private val palette =
            longArrayOf(
                0xFF1E2A17,
                0xFF14292B,
                0xFF18243A,
                0xFF2E1D1A,
                0xFF33251A,
                0xFF2A2A16,
                0xFF2C1A24,
                0xFF1D2B33,
                0xFF26302A,
                0xFF352018,
            )

        /** The same name always gets the same color, on every device and after every start. */
        fun of(title: String): CoverTone {
            // FNV-1a over the bytes, like the other clients.
            var hash = 0xCBF29CE484222325uL
            for (byte in title.encodeToByteArray()) hash = (hash xor byte.toUByte().toULong()) * 0x100000001B3uL
            return CoverTone(Color(palette[(hash % palette.size.toULong()).toInt()]), isFromArt = false)
        }

        /** The first letter or digit of a name, capitalized. Null for names made of symbols. */
        fun initial(name: String): String? = name.firstOrNull { it.isLetterOrDigit() }?.uppercase()

        /** What the art looks like as one color. Null when the pixels say nothing. */
        internal fun of(pixels: IntArray): CoverTone? = dominant(pixels)?.let { CoverTone(readable(it), isFromArt = true) }

        /**
         * Colorful pixels count more than gray ones, and near-black and near-white ones hardly at all:
         * they are outlines, sky and letterboxes.
         */
        private fun dominant(pixels: IntArray): Color? {
            val weight = DoubleArray(BINS)
            val red = DoubleArray(BINS)
            val green = DoubleArray(BINS)
            val blue = DoubleArray(BINS)
            for (pixel in pixels) {
                if ((pixel ushr 24) < 128) continue
                val r = (pixel shr 16 and 0xFF) / 255.0
                val g = (pixel shr 8 and 0xFF) / 255.0
                val b = (pixel and 0xFF) / 255.0
                val high = max(r, max(g, b))
                val low = min(r, min(g, b))
                val chroma = high - low
                val middle = 1 - kotlin.math.abs((high + low) - 1)
                val share = 0.02 + middle * (0.08 + chroma)
                val bin = if (chroma < 0.08) GRAY_BIN else (hue(r, g, b, high, chroma) * HUES).toInt().coerceIn(0, HUES - 1)
                weight[bin] += share
                red[bin] += r * share
                green[bin] += g * share
                blue[bin] += b * share
            }
            val best = weight.indices.maxByOrNull { weight[it] } ?: return null
            if (weight[best] <= 0) return null
            return Color(
                (red[best] / weight[best]).toFloat(),
                (green[best] / weight[best]).toFloat(),
                (blue[best] / weight[best]).toFloat(),
            )
        }

        private fun hue(
            r: Double,
            g: Double,
            b: Double,
            high: Double,
            chroma: Double,
        ): Double {
            val sixth =
                when (high) {
                    r -> ((g - b) / chroma + 6) % 6
                    g -> (b - r) / chroma + 2
                    else -> (r - g) / chroma + 4
                }
            return sixth / 6
        }

        /** Darkens a color until white text on it has a contrast of 7 to 1. */
        private fun readable(color: Color): Color {
            var result = color
            while (result.luminance() > DARK_ENOUGH) {
                result = Color(result.red * 0.9f, result.green * 0.9f, result.blue * 0.9f)
            }
            return result
        }

        private const val HUES = 12
        private const val GRAY_BIN = HUES
        private const val BINS = HUES + 1
        private const val DARK_ENOUGH = 0.09f
    }
}

/** The tone of a cover. It starts with the one of the title and changes once when the art is known. */
@Composable
fun rememberCoverTone(
    url: String?,
    title: String,
): CoverTone {
    val context = LocalPlatformContext.current
    val address = remember(url, MediaUrl.webOrigin) { MediaUrl.resolve(url) }
    var tone by remember(address, title) { mutableStateOf(address?.let(CoverTones::known) ?: CoverTone.of(title)) }
    LaunchedEffect(address, context) {
        if (address != null && !tone.isFromArt) {
            CoverTones.load(context, address)?.let { loaded ->
                if (loaded != tone) tone = loaded
            }
        }
    }
    return tone
}

/** Tones that were read already. Used on the main thread only. */
@OptIn(ExperimentalCoroutinesApi::class)
private object CoverTones {
    private const val MOST = 300
    private const val SAMPLE = 32
    private val pixelDispatcher = Dispatchers.Default.limitedParallelism(2)
    private val known = LinkedHashMap<String, CoverTone>()
    private val inFlight = HashMap<String, Deferred<CoverTone?>>()

    fun known(url: String): CoverTone? = known[MediaUrl.identity(url)]

    suspend fun load(
        context: PlatformContext,
        url: String,
    ): CoverTone? {
        val id = MediaUrl.identity(url)
        known[id]?.let { return it }
        inFlight[id]?.let { existing ->
            try {
                return existing.await()
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
            }
        }
        return coroutineScope {
            val job =
                async {
                    val request =
                        ImageRequest
                            .Builder(context)
                            .data(url)
                            .size(SAMPLE)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .still()
                            .readable()
                            .build()
                    val image = (OnvoImages.loader(context).execute(request) as? SuccessResult)?.image ?: return@async null
                    withContext(pixelDispatcher) {
                        val bitmap = image.toPixels() ?: return@withContext null
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.readPixels(pixels)
                        CoverTone.of(pixels)
                    }
                }
            inFlight[id] = job
            try {
                val tone = job.await() ?: return@coroutineScope null
                if (known.size >= MOST) known.remove(known.keys.first())
                known[id] = tone
                tone
            } finally {
                if (inFlight[id] === job) inFlight.remove(id)
            }
        }
    }
}
