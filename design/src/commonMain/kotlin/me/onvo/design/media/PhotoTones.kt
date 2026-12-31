package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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
 * One directional HSV tone sampled from the outer ring of an avatar or wallpaper photo,
 * matching iOS `PhotoTones.swift`.
 */
@Immutable
data class PhotoTone(
    /** Hue in `[0.0, 1.0)`. */
    val hue: Double,
    /** Saturation in `[0.0, 1.0]`. */
    val saturation: Double,
    /** Brightness/value in `[0.0, 1.0]`. */
    val brightness: Double,
) {
    /** Vivid ring color tuned for contrast on dark or light canvas. */
    fun color(isDark: Boolean): Color {
        val strength = (saturation * 1.7).coerceIn(0.64, 1.0)
        var light = 0.98
        if (!isDark) {
            while (light > 0.62 && approxLuminance(hue, strength, light) > 0.6) {
                light -= 0.02
            }
        }
        return hsvToColor(hue, strength, light)
    }

    companion object {
        fun approxLuminance(
            h: Double,
            s: Double,
            v: Double,
        ): Double {
            fun part(shift: Double): Double {
                val k = (shift + h * 6.0) % 6.0
                return v - v * s * max(0.0, min(k, min(4.0 - k, 1.0)))
            }
            return 0.2126 * part(5.0) + 0.7152 * part(3.0) + 0.0722 * part(1.0)
        }

        fun hsvToRgb(
            h: Double,
            s: Double,
            v: Double,
        ): Triple<Double, Double, Double> {
            val hh = ((h % 1.0) + 1.0) % 1.0 * 6.0
            val c = v * s
            val x = c * (1.0 - abs(hh % 2.0 - 1.0))
            val m = v - c
            val (r1, g1, b1) =
                when (hh.toInt()) {
                    0 -> Triple(c, x, 0.0)
                    1 -> Triple(x, c, 0.0)
                    2 -> Triple(0.0, c, x)
                    3 -> Triple(0.0, x, c)
                    4 -> Triple(x, 0.0, c)
                    else -> Triple(c, 0.0, x)
                }
            return Triple(r1 + m, g1 + m, b1 + m)
        }

        fun hsvToColor(
            h: Double,
            s: Double,
            v: Double,
            alpha: Float = 1f,
        ): Color {
            val (r, g, b) = hsvToRgb(h, s, v)
            return Color(r.toFloat().coerceIn(0f, 1f), g.toFloat().coerceIn(0f, 1f), b.toFloat().coerceIn(0f, 1f), alpha)
        }

        /** WCAG contrast ratio of an RGB color against pure white. */
        fun wcagContrastToWhite(
            r: Double,
            g: Double,
            b: Double,
        ): Double {
            fun linear(c: Double): Double = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            val lum = 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
            return 1.05 / (lum + 0.05)
        }
    }
}

/** Reads 12 directional tones around the edge of a photo, cached in memory (limit 400 URLs). */
@OptIn(ExperimentalCoroutinesApi::class)
object PhotoTones {
    private const val MAX_CACHE = 400
    private const val SAMPLE = 28
    private const val DIRECTIONS = 12
    private val pixelDispatcher = Dispatchers.Default.limitedParallelism(2)
    private val cache = HashMap<String, List<PhotoTone>?>()
    private val inFlight = HashMap<String, Deferred<List<PhotoTone>?>>()

    fun known(url: String): List<PhotoTone>? = cache[MediaUrl.identity(url)]

    fun hasKnown(url: String): Boolean = MediaUrl.identity(url) in cache

    suspend fun load(
        context: PlatformContext,
        url: String,
    ): List<PhotoTone>? {
        val id = MediaUrl.identity(url)
        if (id in cache) return cache[id]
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
                            .size(SAMPLE, SAMPLE)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .still()
                            .readable()
                            .build()
                    val image = (OnvoImages.loader(context).execute(request) as? SuccessResult)?.image ?: return@async null
                    withContext(pixelDispatcher) {
                        val bitmap = image.toPixels() ?: return@withContext null
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.readPixels(pixels)
                        sample(pixels, bitmap.width, bitmap.height)
                    }
                }
            inFlight[id] = job
            try {
                val tones = job.await()
                if (cache.size >= MAX_CACHE) cache.clear()
                cache[id] = tones
                tones
            } finally {
                if (inFlight[id] === job) inFlight.remove(id)
            }
        }
    }

    /** Samples 12 directional tones directly from raw encoded image bytes (used for local photo chat wallpaper). */
    suspend fun fromBytes(
        context: PlatformContext,
        bytes: ByteArray,
    ): List<PhotoTone>? = withContext(pixelDispatcher) {
        val request =
            ImageRequest
                .Builder(context)
                .data(bytes)
                .size(SAMPLE, SAMPLE)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .still()
                .readable()
                .build()
        val image = (OnvoImages.loader(context).execute(request) as? SuccessResult)?.image ?: return@withContext null
        val bitmap = image.toPixels() ?: return@withContext null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.readPixels(pixels)
        sample(pixels, bitmap.width, bitmap.height)
    }

    internal fun sample(
        pixels: IntArray,
        width: Int,
        height: Int,
        directions: Int = DIRECTIONS,
    ): List<PhotoTone>? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        val sumR = DoubleArray(directions)
        val sumG = DoubleArray(directions)
        val sumB = DoubleArray(directions)
        val weights = DoubleArray(directions)
        var wholeR = 0.0
        var wholeG = 0.0
        var wholeB = 0.0
        var wholeW = 0.0

        for (y in 0 until height) {
            val dy = (y + 0.5) / height * 2.0 - 1.0
            for (x in 0 until width) {
                val pixel = pixels[y * width + x]
                val r = ((pixel shr 16) and 0xFF) / 255.0
                val g = ((pixel shr 8) and 0xFF) / 255.0
                val b = (pixel and 0xFF) / 255.0
                val high = max(r, max(g, b))
                val low = min(r, min(g, b))
                val weight = 0.04 + (high - low)
                wholeR += r * weight
                wholeG += g * weight
                wholeB += b * weight
                wholeW += weight

                val dx = (x + 0.5) / width * 2.0 - 1.0
                if (dx * dx + dy * dy <= 0.2) continue
                val turn = ((atan2(dy, dx) / (2.0 * PI) + 1.0) % 1.0) * directions
                val d0 = floor(turn).toInt()
                for (d in d0..(d0 + 1)) {
                    val share = weight * (1.0 - abs(turn - d))
                    val bin = ((d % directions) + directions) % directions
                    sumR[bin] += r * share
                    sumG[bin] += g * share
                    sumB[bin] += b * share
                    weights[bin] += share
                }
            }
        }
        val denom = max(wholeW, 0.0001)
        val avgR = wholeR / denom
        val avgG = wholeG / denom
        val avgB = wholeB / denom
        // Grayscale / desaturated photos fall back to badge color.
        if (max(avgR, max(avgG, avgB)) - min(avgR, min(avgG, avgB)) <= 0.06) return null

        return List(directions) { i ->
            val r: Double
            val g: Double
            val b: Double
            if (weights[i] > 0.0) {
                r = (sumR[i] / weights[i]) * 0.72 + avgR * 0.28
                g = (sumG[i] / weights[i]) * 0.72 + avgG * 0.28
                b = (sumB[i] / weights[i]) * 0.72 + avgB * 0.28
            } else {
                r = avgR
                g = avgG
                b = avgB
            }
            rgbToHsv(r, g, b)
        }
    }

    private fun rgbToHsv(
        r: Double,
        g: Double,
        b: Double,
    ): PhotoTone {
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        val chroma = high - low
        val hue =
            if (chroma <= 1e-6) {
                0.0
            } else {
                val sixth =
                    when (high) {
                        r -> ((g - b) / chroma + 6.0) % 6.0
                        g -> (b - r) / chroma + 2.0
                        else -> (r - g) / chroma + 4.0
                    }
                sixth / 6.0
            }
        val sat = if (high <= 1e-6) 0.0 else chroma / high
        return PhotoTone(hue = hue, saturation = sat, brightness = high)
    }
}

/** Composable helper loading directional [PhotoTone]s off-main-thread for a story ring or avatar. */
@Composable
fun rememberPhotoTones(url: String?): List<PhotoTone>? {
    val context = LocalPlatformContext.current
    val address = remember(url, MediaUrl.webOrigin) { MediaUrl.resolve(url) }
    var tones by remember(address) { mutableStateOf(address?.let(PhotoTones::known)) }
    LaunchedEffect(address, context) {
        if (address != null && !PhotoTones.hasKnown(address)) {
            tones = PhotoTones.load(context, address)
        }
    }
    return tones
}
