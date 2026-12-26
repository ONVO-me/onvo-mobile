package me.onvo.feature.projects.release

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.project.ProjectIntent
import me.onvo.feature.projects.project.ProjectState

/** The game is in the Store. For the first time this deserves more than a short message. */
@Composable
internal fun CelebrationSheet(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val project = state.project ?: return
    val colors = OnvoTheme.colors
    val motion = OnvoTheme.motion
    val haptics = rememberHaptics()
    val arrival = remember { Animatable(if (motion.isReduced) 1f else 0f) }
    val burst = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        haptics.success()
        arrival.animateTo(1f, motion.pop())
    }
    LaunchedEffect(Unit) { if (!motion.isReduced) burst.animateTo(1f, tween(BURST, delayMillis = 140, easing = LinearEasing)) }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page)
            .padding(top = OnvoSpacing.xxl, bottom = OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.xl),
        Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth(), Alignment.Center) {
            val pieces = remember { confetti(listOf(colors.action, colors.accent, colors.text, colors.textTertiary)) }
            Canvas(Modifier.matchParentSize()) {
                val time = burst.value
                if (time <= 0f || time >= 1f) return@Canvas
                for (piece in pieces) {
                    val way = piece.way(time)
                    val at = center + Offset(way.x * size.width, way.y * size.height)
                    val side = piece.size.dp.toPx()
                    rotate(piece.turn * time * 360f, at) {
                        drawRoundRect(
                            piece.color,
                            at - Offset(side / 2, side / 4),
                            Size(side, side / 2),
                            CornerRadius(side / 6),
                            alpha = ((1f - time) * 2.4f).coerceIn(0f, 1f),
                        )
                    }
                }
            }
            CoverImage(
                project.listing.cover,
                StudioText.title(project),
                Modifier.clearAndSetSemantics {}.widthIn(max = 300.dp).graphicsLayer {
                    val size = 0.82f + 0.18f * arrival.value
                    scaleX = size
                    scaleY = size
                    rotationZ = (1f - arrival.value) * -5f
                    alpha = arrival.value.coerceIn(0f, 1f)
                },
                radius = OnvoRadius.xxl,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            Text(
                tr("projects.celebration.title", "title" to StudioText.title(project)),
                Modifier.semantics { heading() },
                style = OnvoTheme.type.title,
                color = colors.text,
                textAlign = TextAlign.Center,
            )
            Text(
                tr("projects.celebration.body"),
                Modifier.widthIn(max = 360.dp),
                style = OnvoTheme.type.callout,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(
                tr("studio.next.share"),
                { onIntent(ProjectIntent.Share) },
                icon = OnvoIcon.Share,
                size = ButtonSize.Large,
                fullWidth = true,
            )
            OnvoButton(
                tr("studio.store.view"),
                { onIntent(ProjectIntent.OpenStore()) },
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
            )
            OnvoButton(tr("projects.celebration.later"), { onIntent(ProjectIntent.CloseSheet) }, kind = ButtonKind.Plain, fullWidth = true)
        }
    }
}

/** One piece of paper. Its way is a throw: out from the middle, then down. */
private class Piece(
    val angle: Float,
    val force: Float,
    val size: Float,
    val turn: Float,
    val color: Color,
) {
    /** Parts of the width and the height, from the middle. */
    fun way(time: Float): Offset {
        val reach = force * (1f - (1f - time) * (1f - time))
        return Offset(cos(angle) * reach, sin(angle) * reach * 1.1f + time * time * 0.55f)
    }
}

private fun confetti(colors: List<Color>): List<Piece> {
    val random = Random(7)
    return List(PIECES) { index ->
        Piece(
            angle = random.nextFloat() * 2 * PI.toFloat(),
            force = 0.35f + random.nextFloat() * 0.35f,
            size = 7f + random.nextFloat() * 8f,
            turn = random.nextFloat() * 4f - 2f,
            color = colors[index % colors.size],
        )
    }
}

private const val PIECES = 44
private const val BURST = 1900
