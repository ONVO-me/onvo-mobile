package me.onvo.feature.player.controls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme

/** What drives [VoiceAura]: either a measured microphone level or a speaking boolean. */
sealed interface VoiceAuraSource {
    data class Level(
        val level: Double,
    ) : VoiceAuraSource

    data class Talking(
        val isTalking: Boolean,
    ) : VoiceAuraSource
}

/** Smooth asymmetric envelope: rises in a moment (45ms), falls in a third of a second (220ms). */
class VoiceGlide {
    var value: Double = 0.0
        private set
    var target: Double = 0.0

    fun step(seconds: Double) {
        val tau = if (target > value) RISE else FALL
        value += (target - value) * (1.0 - exp(-max(seconds, 0.0) / tau))
        if (abs(target - value) < 0.002) value = target
    }

    val isResting: Boolean get() = value == 0.0 && target == 0.0

    companion object {
        private const val RISE = 0.045
        private const val FALL = 0.22

        /** Multi-harmonic organic wave for remote speakers whose raw dB isn't metered locally. */
        fun murmur(atSeconds: Double): Double {
            val wave = sin(atSeconds * 7.1) * 0.22 + sin(atSeconds * 11.3 + 1.7) * 0.16 + sin(atSeconds * 3.2 + 0.6) * 0.12
            return min(0.95, max(0.2, 0.52 + wave))
        }
    }
}

/**
 * Radial lemon voice aura around a live mic button or speaking avatar.
 * Rests completely (0 frame callbacks) when quiet, caps active redraws to ~30 FPS, keeps state
 * reads strictly in the draw phase, and reuses a cached radial [Brush] with zero per-frame
 * allocations.
 */
@Composable
internal fun VoiceAura(
    source: VoiceAuraSource,
    modifier: Modifier = Modifier,
    reach: Float = 0.62f,
    hasRim: Boolean = false,
    isSquare: Boolean = false,
) {
    val isStill = LocalReduceMotion.current
    val glide = remember { VoiceGlide() }
    val loudState = remember { mutableDoubleStateOf(0.0) }

    val isWanted =
        when (source) {
            is VoiceAuraSource.Level -> {
                glide.target = source.level.coerceIn(0.0, 1.0)
                !glide.isResting
            }
            is VoiceAuraSource.Talking -> {
                if (!source.isTalking) glide.target = 0.0
                source.isTalking || !glide.isResting
            }
        }

    LaunchedEffect(source, isStill, isWanted) {
        if (!isWanted) {
            loudState.doubleValue = 0.0
            return@LaunchedEffect
        }
        var lastDrawNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastDrawNanos != 0L && nanos - lastDrawNanos < VOICE_FRAME_INTERVAL_NANOS) return@withFrameNanos
                val dt = if (lastDrawNanos == 0L) 0.033 else ((nanos - lastDrawNanos) / 1_000_000_000.0).coerceAtMost(0.1)
                lastDrawNanos = nanos
                if (source is VoiceAuraSource.Talking) {
                    glide.target = if (source.isTalking) (if (isStill) 0.6 else VoiceGlide.murmur(nanos / 1_000_000_000.0)) else 0.0
                }
                glide.step(dt)
                loudState.doubleValue = glide.value
            }
            if (glide.isResting && (source !is VoiceAuraSource.Talking || !source.isTalking)) break
        }
    }

    val lemon = OnvoColors.Lemon
    Spacer(
        modifier.drawWithCache {
            val glowCenter = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension / 2f
            val maxGlowRadius = (baseRadius * (1f + reach) * 1.06f).coerceAtLeast(1f)
            val rimStrokeWidth = 2.5.dp.toPx()
            val rimStroke = Stroke(rimStrokeWidth)
            val rimRadius = baseRadius + rimStrokeWidth
            val glowBrush =
                Brush.radialGradient(
                    0.30f to lemon.copy(alpha = 0.75f),
                    0.55f to lemon.copy(alpha = 0.42f),
                    0.80f to lemon.copy(alpha = 0.12f),
                    1.00f to Color.Transparent,
                    center = glowCenter,
                    radius = maxGlowRadius,
                )
            onDrawBehind {
                val loud = loudState.doubleValue
                if (loud <= 0.002) return@onDrawBehind
                val v = loud.toFloat()
                val scale = if (isStill) 0.6f else v
                val glowScale = (0.72f + 0.34f * scale) / 1.06f
                val glowAlpha = min(1f, v * 1.5f)
                withTransform({ scale(glowScale, glowScale, pivot = glowCenter) }) {
                    drawCircle(
                        brush = glowBrush,
                        radius = maxGlowRadius,
                        center = glowCenter,
                        alpha = glowAlpha,
                    )
                }
                val discAlpha = min(1f, v * 2.4f) * 0.42f
                if (isSquare) {
                    val pad = baseRadius * 0.2f * scale
                    val corner = CornerRadius(size.minDimension * 0.28f + pad * 0.3f)
                    drawRoundRect(
                        color = lemon.copy(alpha = discAlpha),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2f, size.height + pad * 2f),
                        cornerRadius = corner,
                    )
                    if (hasRim) {
                        val rimCorner = CornerRadius(size.minDimension * 0.28f + rimStrokeWidth * 0.5f)
                        drawRoundRect(
                            color = lemon.copy(alpha = min(1f, v * 4f)),
                            topLeft = Offset(-rimStrokeWidth, -rimStrokeWidth),
                            size = Size(size.width + rimStrokeWidth * 2f, size.height + rimStrokeWidth * 2f),
                            cornerRadius = rimCorner,
                            style = rimStroke,
                        )
                    }
                } else {
                    drawCircle(
                        color = lemon.copy(alpha = discAlpha),
                        radius = baseRadius * (1f + 0.2f * scale),
                        center = glowCenter,
                    )
                    if (hasRim) {
                        drawCircle(
                            color = lemon.copy(alpha = min(1f, v * 4f)),
                            radius = rimRadius,
                            center = glowCenter,
                            style = rimStroke,
                        )
                    }
                }
            }
        },
    )
}

/** Four compact animated equalizer bars indicating active speech, capped to ~30 FPS. */
@Composable
internal fun VoiceBars(
    modifier: Modifier = Modifier,
    isMoving: Boolean = true,
    height: Dp = 11.dp,
    color: Color = OnvoTheme.colors.accent,
) {
    val reduceMotion = LocalReduceMotion.current
    val timeSecState = remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(isMoving, reduceMotion) {
        if (!isMoving || reduceMotion) return@LaunchedEffect
        var lastDrawNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastDrawNanos != 0L && nanos - lastDrawNanos < VOICE_FRAME_INTERVAL_NANOS) return@withFrameNanos
                lastDrawNanos = nanos
                timeSecState.doubleValue = nanos / 1_000_000_000.0
            }
        }
    }
    Canvas(modifier.size(width = height * 1.25f, height = height)) {
        val timeSec = timeSecState.doubleValue
        val barWidth = size.width / 7f
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
        for (bar in 0 until 4) {
            val level =
                if (reduceMotion || !isMoving) {
                    STILL_LEVELS[bar]
                } else {
                    VoiceGlide.murmur(timeSec * 1.15 + bar * 1.9).toFloat()
                }
            val barHeight = max(barWidth, size.height * level)
            drawRoundRect(
                color = color,
                topLeft = Offset(x = bar * barWidth * 2f, y = (size.height - barHeight) / 2f),
                size = Size(width = barWidth, height = barHeight),
                cornerRadius = corner,
            )
        }
    }
}

/** ~30 FPS cap for voice overlay indicators so active gameplay retains maximum GPU headroom. */
internal const val VOICE_FRAME_INTERVAL_NANOS = 33_333_333L

private val STILL_LEVELS = floatArrayOf(0.5f, 0.9f, 0.7f, 0.4f)
