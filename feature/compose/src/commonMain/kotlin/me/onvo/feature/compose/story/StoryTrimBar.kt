package me.onvo.feature.compose.story

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.compose.picture.decodePicture
import me.onvo.platform.media.PlatformMedia

/** Filmstrip scrubber with draggable start/end handles and audio mute toggle for story videos. */
@Composable
internal fun StoryTrimBar(
    clip: StoryClipDraft,
    longestClip: Double?,
    clipLoop: StoryClipLoop,
    onCut: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isMuted by clipLoop.isMuted.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    var frames by remember(clip.file) { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var pulled by remember { mutableStateOf<Pair<Boolean, Double>?>(null) }

    LaunchedEffect(clip.file) {
        val raw = PlatformMedia.video.thumbnails(clip.file, count = 9, maxPixels = 160)
        frames = withContext(Dispatchers.Default) { raw.mapNotNull { decodePicture(it, 160) } }
    }

    val shownStart = if (pulled?.first == true) pulled!!.second else clip.start
    val shownEnd = if (pulled?.first == false) pulled!!.second else clip.end
    val shownLength = (shownEnd - shownStart).coerceAtLeast(0.0)

    Column(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0f), Color.Black.copy(alpha = 0.85f), Color.Black),
                ),
            ).padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        storyClock(shownLength),
                        style = OnvoTheme.type.label.tabular(),
                        color = Color.White,
                    )
                    if (longestClip != null) {
                        Text(
                            "/ " + storyClock(min(longestClip, clip.duration)),
                            style = OnvoTheme.type.label.tabular(),
                            color = Color.White.copy(alpha = 0.6f),
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                icon = if (isMuted) OnvoIcon.SpeakerOff else OnvoIcon.Speaker,
                label = tr(if (isMuted) "stories.video.unmute" else "stories.video.mute"),
                onClick = { clipLoop.toggleMuted() },
                surface = IconButtonSurface.Fill,
                size = 36.dp,
            )
        }

        val trimLabel = tr("stories.video.trim")
        val clockValue = storyClock(shownLength)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(STRIP_HEIGHT)
                    .semantics {
                        contentDescription = trimLabel
                        stateDescription = clockValue
                    },
            ) {
                val density = LocalDensity.current
                val gripPx = with(density) { GRIP_WIDTH.toPx() }
                val totalPx = with(density) { maxWidth.toPx() }
                val innerPx = max(1f, totalPx - 2f * gripPx)
                val safeDuration = max(0.1, clip.duration)
                val leftPx = gripPx + innerPx * (shownStart / safeDuration).toFloat()
                val rightPx = gripPx + innerPx * (shownEnd / safeDuration).toFloat()

                // Filmstrip thumbnails
                Row(
                    Modifier
                        .offset { IntOffset(gripPx.roundToInt(), 0) }
                        .width(with(density) { innerPx.toDp() })
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.12f)),
                ) {
                    for (frame in frames) {
                        Image(
                            bitmap = frame,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }

                // Dimmed excluded regions
                val leftDim = max(0f, leftPx - gripPx)
                if (leftDim > 0.5f) {
                    Box(
                        Modifier
                            .offset { IntOffset(gripPx.roundToInt(), 0) }
                            .width(with(density) { leftDim.toDp() })
                            .fillMaxHeight()
                            .background(Color.Black.copy(alpha = 0.62f)),
                    )
                }
                val rightDim = max(0f, gripPx + innerPx - rightPx)
                if (rightDim > 0.5f) {
                    Box(
                        Modifier
                            .offset { IntOffset(rightPx.roundToInt(), 0) }
                            .width(with(density) { rightDim.toDp() })
                            .fillMaxHeight()
                            .background(Color.Black.copy(alpha = 0.62f)),
                    )
                }

                // Lemon frame border
                val borderW = max(0f, rightPx - leftPx) + 2f * gripPx
                Box(
                    Modifier
                        .offset { IntOffset((leftPx - gripPx).roundToInt(), 0) }
                        .width(with(density) { borderW.toDp() })
                        .fillMaxHeight()
                        .border(3.dp, OnvoTheme.colors.action, RoundedCornerShape(10.dp)),
                )

                val latestClip by rememberUpdatedState(clip)
                val latestLongest by rememberUpdatedState(longestClip)
                val latestCut by rememberUpdatedState(onCut)

                // Start handle
                TrimHandle(
                    isStart = true,
                    offsetPx = leftPx - gripPx,
                    onDragStart = { haptics.tap() },
                    onDragDelta = { dx ->
                        val c = latestClip
                        val base = pulled?.takeIf { it.first }?.second ?: c.start
                        val most = latestLongest ?: Double.POSITIVE_INFINITY
                        var at = base + (dx / innerPx) * c.duration
                        at = min(max(0.0, at), c.end - StoryClipDraft.SHORTEST)
                        at = max(at, c.end - most)
                        pulled = true to at
                        clipLoop.look(at)
                    },
                    onDragEnd = {
                        val p = pulled ?: return@TrimHandle
                        pulled = null
                        latestCut(p.second, latestClip.end)
                        clipLoop.restart()
                    },
                )

                // End handle
                TrimHandle(
                    isStart = false,
                    offsetPx = rightPx,
                    onDragStart = { haptics.tap() },
                    onDragDelta = { dx ->
                        val c = latestClip
                        val base = pulled?.takeIf { !it.first }?.second ?: c.end
                        val most = latestLongest ?: Double.POSITIVE_INFINITY
                        var at = base + (dx / innerPx) * c.duration
                        at = max(min(c.duration, at), c.start + StoryClipDraft.SHORTEST)
                        at = min(at, c.start + most)
                        pulled = false to at
                        clipLoop.look(at)
                    },
                    onDragEnd = {
                        val p = pulled ?: return@TrimHandle
                        pulled = null
                        latestCut(latestClip.start, p.second)
                        clipLoop.restart()
                    },
                )
            }
        }
    }
}

@Composable
private fun TrimHandle(
    isStart: Boolean,
    offsetPx: Float,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val dragStart by rememberUpdatedState(onDragStart)
    val dragDelta by rememberUpdatedState(onDragDelta)
    val dragEnd by rememberUpdatedState(onDragEnd)
    val shape =
        RoundedCornerShape(
            topStart = if (isStart) 10.dp else 0.dp,
            bottomStart = if (isStart) 10.dp else 0.dp,
            topEnd = if (isStart) 0.dp else 10.dp,
            bottomEnd = if (isStart) 0.dp else 10.dp,
        )
    // Extra 12dp horizontal touch slop around the 16dp handle
    val hitPad = 12.dp
    val density = LocalDensity.current
    val hitPadPx = with(density) { hitPad.toPx() }
    Box(
        Modifier
            .offset { IntOffset((offsetPx - hitPadPx).roundToInt(), 0) }
            .width(GRIP_WIDTH + hitPad * 2)
            .fillMaxHeight()
            .pointerInput(isStart) {
                detectHorizontalDragGestures(
                    onDragStart = { dragStart() },
                    onDragEnd = { dragEnd() },
                    onDragCancel = { dragEnd() },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragDelta(dragAmount)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(GRIP_WIDTH)
                .fillMaxHeight()
                .background(OnvoTheme.colors.action, shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(3.dp, 18.dp).background(OnvoTheme.colors.onAction, OnvoShape.pill))
        }
    }
}

/** Formats seconds as `"0:12"`. */
internal fun storyClock(seconds: Double): String {
    val whole = max(0, seconds.roundToInt())
    val mins = whole / 60
    val secs = whole % 60
    return "$mins:${secs.toString().padStart(2, '0')}"
}

private val STRIP_HEIGHT = 52.dp
private val GRIP_WIDTH = 16.dp
