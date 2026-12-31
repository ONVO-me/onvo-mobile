package me.onvo.feature.membership.plan

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.resources.Res
import me.onvo.design.resources.person_leo
import me.onvo.design.resources.person_maya
import me.onvo.design.resources.person_sana
import me.onvo.design.resources.plan_scene_creator
import me.onvo.design.resources.plan_scene_plus
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.feature.membership.gift.PagesStage
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * Editorial hero card at the top of Plans and Gift sheets: large title + popping [BadgeSeal]
 * over a softly panning cinematic stage ([plan_scene_plus] with live voice pill for Plus,
 * [plan_scene_creator] with prompt bubble + play pill for Creator).
 */
@Composable
internal fun PlanHero(
    art: BadgeArtwork,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    isSealed: Boolean = true,
    person: Author? = null,
    isAboutPage: Boolean = false,
) {
    val colors = OnvoTheme.colors
    val isCreator = art != BadgeArtwork.Plus && art != BadgeArtwork.Onvo && art != BadgeArtwork.Business
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp).semantics(mergeDescendants = true) { heading() },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = OnvoTheme.type.largeTitle.copy(fontSize = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.2).sp),
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isSealed) {
                    BadgeSeal(art, size = 32.dp)
                }
            }
            if (text.isNotEmpty()) {
                Text(text, style = OnvoTheme.type.body, color = colors.textSecondary)
            }
            if (!note.isNullOrEmpty()) {
                Text(note, style = OnvoTheme.type.meta, color = colors.textTertiary)
            }
        }
        when {
            isCreator -> IdeaStage()
            isAboutPage -> PagesStage(person)
            else -> RoomStage(person)
        }
    }
}

@Composable
private fun PlanStage(
    scene: DrawableResource,
    content: @Composable () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val progress =
        if (reduceMotion) {
            null
        } else {
            rememberInfiniteTransition(label = "planStage").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 14_000), RepeatMode.Reverse),
                label = "pan",
            )
        }
    val shape = RoundedCornerShape(30.dp)

    Box(
        Modifier
            .fillMaxWidth()
            .height(206.dp)
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        Image(
            painter = painterResource(scene),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier.fillMaxSize().graphicsLayer {
                    val p = progress?.value
                    val scale = if (p == null) 1.04f else 1.02f + 0.12f * p
                    scaleX = scale
                    scaleY = scale
                    translationX = if (p == null) 0f else 8f - 18f * p
                },
        )
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val scrim =
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.16f),
                        0.5f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.36f),
                    )
                onDrawBehind { drawRect(scrim) }
            },
        )
        Box(Modifier.fillMaxSize().padding(12.dp)) {
            content()
        }
    }
}

@Composable
private fun RoomStage(person: Author?) {
    val reduceMotion = LocalReduceMotion.current
    var talkingIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        while (true) {
            delay(1600)
            talkingIndex = (talkingIndex + 1) % 4
        }
    }
    val samples = remember { listOf(Res.drawable.person_leo, Res.drawable.person_maya, Res.drawable.person_sana) }
    PlanStage(Res.drawable.plan_scene_plus) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                Modifier
                    .background(Color.Black.copy(alpha = 0.52f), OnvoShape.pill)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).background(OnvoColors.Lemon, CircleShape))
                Text(
                    tr("games.card.playing", "count" to 4),
                    style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .glass(shape = OnvoShape.pill)
                    .padding(start = 14.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .then(if (talkingIndex == 0) Modifier.border(2.5.dp, OnvoColors.Lemon, CircleShape) else Modifier),
                    ) {
                        Avatar(person?.avatarUrl, person?.name.orEmpty(), size = 38.dp)
                    }
                    samples.forEachIndexed { idx, res ->
                        val isTalking = talkingIndex == idx + 1
                        Image(
                            painter = painterResource(res),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .then(if (isTalking) Modifier.border(2.5.dp, OnvoColors.Lemon, CircleShape) else Modifier),
                        )
                    }
                }
                VoiceWave(Modifier.weight(1f).height(26.dp))
                Box(
                    Modifier.size(40.dp).background(OnvoColors.Lemon, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OnvoIcon.Mic, null, isSolid = true, size = 20.dp, tint = OnvoColors.Ink)
                }
            }
        }
    }
}

@Composable
private fun IdeaStage() {
    val bubbleShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
    PlanStage(Res.drawable.plan_scene_creator) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    tr("membership.creator.badge"),
                    style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.Medium),
                    color = OnvoColors.Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .background(OnvoColors.Lemon, bubbleShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .background(Color.Black.copy(alpha = 0.56f), OnvoShape.pill)
                    .padding(start = 20.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr("membership.plan.creator"),
                    style = OnvoTheme.type.headline,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(40.dp).background(Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OnvoIcon.Play, null, isSolid = true, size = 18.dp, tint = Color.Black)
                }
            }
        }
    }
}

/** Animated voice waveform bars inside [RoomStage], capped to ~30 FPS with draw-phase reads. */
@Composable
internal fun VoiceWave(
    modifier: Modifier = Modifier,
    color: Color = OnvoColors.Lemon,
) {
    val reduceMotion = LocalReduceMotion.current
    val timeState = remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        var lastDrawNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastDrawNanos != 0L && nanos - lastDrawNanos < WAVE_FRAME_INTERVAL_NANOS) return@withFrameNanos
                lastDrawNanos = nanos
                timeState.doubleValue = nanos / 1_000_000_000.0
            }
        }
    }
    Canvas(modifier) {
        val time = timeState.doubleValue
        val step = 6.dp.toPx()
        val count = (size.width / step).toInt().coerceAtLeast(1)
        val barWidth = 3.dp.toPx()
        val halfBar = 1.5.dp.toPx()
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
        for (index in 0 until count) {
            val edge = sin(PI * (index + 0.5) / count)
            val level =
                if (reduceMotion) {
                    0.5 * edge
                } else {
                    abs(sin(time * 3.1 + index * 0.55) * 0.55 + sin(time * 5.3 + index * 1.7) * 0.45) * edge
                }
            val barH = max(barWidth, (size.height * level).toFloat())
            drawRoundRect(
                color = color,
                topLeft = Offset(index * step + halfBar, (size.height - barH) / 2f),
                size = Size(barWidth, barH),
                cornerRadius = corner,
            )
        }
    }
}

private const val WAVE_FRAME_INTERVAL_NANOS = 33_333_333L
