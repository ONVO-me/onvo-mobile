package me.onvo.design.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoTheme

/**
 * 3-stop vertical + subtle radial ambient wash tone-mapped from a look or chat theme preview image,
 * matching iOS `LookColors.swift`. Runs pixel sampling off the main thread on a bounded dispatcher
 * and caches results by `(url, isDark)` so swiping cards stays smooth on mid-range GPUs.
 */
@Immutable
data class LookGlowPalette(
    val top: Color,
    val middle: Color,
    val bottom: Color,
)

@OptIn(ExperimentalCoroutinesApi::class)
object LookColors {
    private const val MAX_CACHE = 96
    private const val SAMPLE_W = 24
    private const val SAMPLE_H = 40
    private val worker = Dispatchers.Default.limitedParallelism(2)
    private val cache = LinkedHashMap<String, LookGlowPalette>()

    fun known(
        url: String,
        isDark: Boolean,
    ): LookGlowPalette? = cache[key(url, isDark)]

    suspend fun load(
        context: PlatformContext,
        url: String,
        isDark: Boolean,
    ): LookGlowPalette? {
        val k = key(url, isDark)
        cache[k]?.let { return it }
        val request =
            ImageRequest
                .Builder(context)
                .data(url)
                .size(SAMPLE_W, SAMPLE_H)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .still()
                .readable()
                .build()
        val image = (OnvoImages.loader(context).execute(request) as? SuccessResult)?.image ?: return null
        val palette =
            withContext(worker) {
                val bitmap = image.toPixels() ?: return@withContext null
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.readPixels(pixels)
                extract(pixels, bitmap.width, bitmap.height, isDark)
            } ?: return null
        if (cache.size >= MAX_CACHE) cache.remove(cache.keys.first())
        cache[k] = palette
        return palette
    }

    suspend fun fromBytes(
        context: PlatformContext,
        bytes: ByteArray,
        isDark: Boolean,
    ): LookGlowPalette? = withContext(worker) {
        val request =
            ImageRequest
                .Builder(context)
                .data(bytes)
                .size(SAMPLE_W, SAMPLE_H)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .still()
                .readable()
                .build()
        val image = (OnvoImages.loader(context).execute(request) as? SuccessResult)?.image ?: return@withContext null
        val bitmap = image.toPixels() ?: return@withContext null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.readPixels(pixels)
        extract(pixels, bitmap.width, bitmap.height, isDark)
    }

    private fun key(
        url: String,
        isDark: Boolean,
    ) = "${MediaUrl.identity(url)}|$isDark"

    private fun extract(
        pixels: IntArray,
        width: Int,
        height: Int,
        isDark: Boolean,
    ): LookGlowPalette? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        val third = max(1, height / 3)
        return LookGlowPalette(
            top = bandColor(pixels, width, 0, third, isDark),
            middle = bandColor(pixels, width, third, min(height, third * 2), isDark),
            bottom = bandColor(pixels, width, min(height - 1, third * 2), height, isDark),
        )
    }

    private fun bandColor(
        pixels: IntArray,
        width: Int,
        startY: Int,
        endY: Int,
        isDark: Boolean,
    ): Color {
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var count = 0
        for (y in startY until endY) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val p = pixels[rowOffset + x]
                rSum += ((p shr 16) and 0xFF) / 255.0
                gSum += ((p shr 8) and 0xFF) / 255.0
                bSum += (p and 0xFF) / 255.0
                count++
            }
        }
        if (count == 0) return if (isDark) Color.Black else Color.White
        return toneMap(rSum / count, gSum / count, bSum / count, isDark)
    }

    /** Exact iOS `LookColors` dark/light tone-mapping curve so text stays readable over every look. */
    private fun toneMap(
        r: Double,
        g: Double,
        b: Double,
        isDark: Boolean,
    ): Color {
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        val spread = high - low
        val sureness = ((high - 0.03) / 0.14).coerceIn(0.0, 1.0)
        val strength = if (high > 0.0) (spread / high) * sureness else 0.0
        val tr = if (spread > 0.0) (r - low) / spread else 1.0
        val tg = if (spread > 0.0) (g - low) / spread else 1.0
        val tb = if (spread > 0.0) (b - low) / spread else 1.0

        return if (isDark) {
            val base = 0.07 + 0.18 * sqrt(high)
            val or = base * (1.0 - strength * 0.88 * (1.0 - tr))
            val og = base * (1.0 - strength * 0.88 * (1.0 - tg))
            val ob = base * (1.0 - strength * 0.88 * (1.0 - tb))
            Color(or.toFloat().coerceIn(0f, 1f), og.toFloat().coerceIn(0f, 1f), ob.toFloat().coerceIn(0f, 1f))
        } else {
            var lr = 0.985 * (1.0 - strength * 0.36 * (1.0 - tr))
            var lg = 0.985 * (1.0 - strength * 0.36 * (1.0 - tg))
            var lb = 0.985 * (1.0 - strength * 0.36 * (1.0 - tb))
            val seen = 0.2126 * lr + 0.7152 * lg + 0.0722 * lb
            if (seen < 0.8 && seen < 1.0) {
                val lift = (0.8 - seen) / (1.0 - seen)
                lr += (1.0 - lr) * lift
                lg += (1.0 - lg) * lift
                lb += (1.0 - lb) * lift
            }
            Color(lr.toFloat().coerceIn(0f, 1f), lg.toFloat().coerceIn(0f, 1f), lb.toFloat().coerceIn(0f, 1f))
        }
    }
}

/**
 * Full-bleed adaptive glow backdrop with 400ms crossfade between look/theme URLs.
 * Falls back to plain [OnvoTheme.colors.canvas] when Reduce Transparency is enabled.
 */
@Composable
fun LookLight(
    url: String?,
    modifier: Modifier = Modifier,
    overridePalette: LookGlowPalette? = null,
) {
    val colors = OnvoTheme.colors
    if (LocalReduceMotion.current) {
        Box(modifier.fillMaxSize().background(colors.canvas))
        return
    }
    val context = LocalPlatformContext.current
    val address = remember(url, MediaUrl.webOrigin) { MediaUrl.resolve(url) }
    var current by remember(colors.isDark) {
        mutableStateOf(overridePalette ?: address?.let { LookColors.known(it, colors.isDark) })
    }
    var previous by remember(colors.isDark) { mutableStateOf<LookGlowPalette?>(null) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(address, overridePalette, colors.isDark) {
        val next = overridePalette ?: address?.let { LookColors.load(context, it, colors.isDark) }
        if (next != current) {
            previous = current
            current = next
            fade.snapTo(0f)
            fade.animateTo(1f, tween(durationMillis = 400, easing = EaseInOut))
            delay(100)
            previous = null
        }
    }

    Box(modifier.fillMaxSize().background(colors.canvas)) {
        previous?.let { GlowCanvas(it, alpha = 1f) }
        current?.let { GlowCanvas(it, alpha = fade.value) }
    }
}

@Composable
private fun GlowCanvas(
    palette: LookGlowPalette,
    alpha: Float,
) {
    Canvas(Modifier.fillMaxSize()) {
        if (alpha <= 0f || size.maxDimension <= 0f) return@Canvas
        drawRect(
            brush =
                Brush.verticalGradient(
                    0f to palette.top.copy(alpha = alpha),
                    0.5f to palette.middle.copy(alpha = alpha),
                    1f to palette.bottom.copy(alpha = alpha),
                ),
        )
        drawCircle(
            brush =
                Brush.radialGradient(
                    colors = listOf(palette.middle.copy(alpha = alpha * 0.45f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.42f),
                    radius = size.maxDimension * 0.7f,
                ),
        )
    }
}
