package me.onvo.feature.compose.story

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.media.GameCover
import me.onvo.design.media.RawVideoSurface
import me.onvo.design.media.artScrim
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.stories.StoryFrameShape
import me.onvo.domain.stories.StoryGuide
import me.onvo.domain.stories.StoryPlacement
import me.onvo.domain.stories.StoryPoint
import me.onvo.domain.stories.StoryRect
import me.onvo.domain.stories.StorySize

/** Where the bin for stickers is, as a share of the picture. */
private const val BIN_TOP = 0.86f

/**
 * The story as others are going to see it, and the table it is made on: the photo moves under the
 * fingers, and so does every sticker.
 *
 * @param writing a sticker whose words are in a field above, so that it is not there twice.
 */
@Composable
internal fun StoryStage(
    state: StoryState,
    painter: StoryPainter,
    onIntent: (StoryIntent) -> Unit,
    onEdit: (Sticker) -> Unit,
    modifier: Modifier = Modifier,
    writing: String? = null,
    showsWords: Boolean = true,
    /** Off while the pen draws, which shows its lines itself. */
    showsInk: Boolean = true,
    clipLoop: StoryClipLoop? = null,
    onTapCanvas: () -> Unit = {},
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var held by remember { mutableStateOf<String?>(null) }
    var isOverBin by remember { mutableStateOf(false) }
    var settledLines by remember { mutableStateOf<Set<StoryLine>>(emptySet()) }
    var guides by remember { mutableStateOf<Set<StoryGuide>>(emptySet()) }
    val now by rememberUpdatedState(state)
    val edit by rememberUpdatedState(onEdit)
    val tapCanvas by rememberUpdatedState(onTapCanvas)
    val haptics = LocalHapticFeedback.current
    val preview = tr("stories.composer.preview")

    fun alignment(
        besides: String?,
        edges: Boolean,
    ): StoryAlignment {
        val space = StoryAlignment.CANVAS
        val boxes =
            now.decor.stickers
                .filter { it.id != besides }
                .map { item ->
                    val sz = painter.size(item, StoryPainter.WIDE)
                    StoryAlignment.box(
                        center = StoryPoint(item.x * space.width, item.y * space.height),
                        size = StorySize(sz.width.toDouble(), sz.height.toDouble()),
                        angleRadians = item.shownRotation * PI / 180.0,
                    )
                }.toMutableList()
        if (edges) boxes += StoryRect(0.0, 0.0, space.width, space.height)
        return StoryAlignment(space, boxes)
    }

    Box(
        modifier
            .clip(OnvoShape.xxl)
            .background(Color(0xFF151812))
            .onSizeChanged { size = it }
            .semantics { contentDescription = preview }
            .pointerInput(painter) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val canvas = Size(this.size.width.toFloat(), this.size.height.toFloat())
                    val touched = painter.hit(now.decor, down.position, canvas, reach = 24.dp.toPx())
                    var hasMoved = false
                    var loosePlace: StoryPlacement? = null
                    var looseSticker: Sticker? = touched
                    if (touched != null) onIntent(StoryIntent.RaiseSticker(touched.id))
                    do {
                        val event = awaitPointerEvent()
                        val pan = event.calculatePan()
                        val zoom = event.calculateZoom()
                        val turn = event.calculateRotation()
                        if (!hasMoved) {
                            val way =
                                event.changes
                                    .firstOrNull { it.id == down.id }
                                    ?.position
                                    ?.minus(down.position)
                                    ?.getDistance() ?: 0f
                            hasMoved = way > viewConfiguration.touchSlop || event.changes.count { it.pressed } > 1
                            if (hasMoved && touched != null) held = touched.id
                        }
                        if (hasMoved) {
                            if (touched != null) {
                                val base = looseSticker ?: now.decor.stickers.firstOrNull { it.id == touched.id }
                                if (base != null) {
                                    val moved =
                                        base.moved(pan.x / canvas.width, pan.y / canvas.height).resized(zoom).turned(turn)
                                    looseSticker = moved
                                    val sz = painter.size(moved, StoryPainter.WIDE)
                                    val aligned =
                                        moved.aligned(
                                            sz.width,
                                            sz.height,
                                            StoryAlignment.CANVAS,
                                            alignment(besides = touched.id, edges = false),
                                        )
                                    val upright = if (aligned.isUpright) setOf(StoryGuide.Upright) else emptySet()
                                    if ((aligned.lines - settledLines).isNotEmpty() || (upright - guides).isNotEmpty()) {
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    }
                                    settledLines = aligned.lines
                                    guides = upright
                                    onIntent(StoryIntent.PutSticker(aligned.sticker))
                                }
                                val finger = event.calculateCentroid(useCurrent = true)
                                val isIn =
                                    finger != Offset.Unspecified &&
                                        finger.y / canvas.height > BIN_TOP &&
                                        finger.x / canvas.width in 0.35f..0.65f
                                if (isIn && !isOverBin) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                if (event.changes.any { it.pressed }) isOverBin = isIn
                            } else if (
                                now.kind == SavedStory.Kind.Photo &&
                                now.photo != null &&
                                (pan != Offset.Zero || zoom != 1f || turn != 0f)
                            ) {
                                val bmp = now.photo!!
                                val base = loosePlace ?: now.placement
                                val next =
                                    base.copy(
                                        x = base.x + pan.x / canvas.width,
                                        y = base.y + pan.y / canvas.height,
                                        scale =
                                            (base.scale * zoom).coerceIn(
                                                StoryPlacement.SCALES.start,
                                                StoryPlacement.SCALES.endInclusive,
                                            ),
                                        angle = base.angle + turn * PI / 180.0,
                                    )
                                loosePlace = next
                                val settled =
                                    next.aligned(
                                        photo = StorySize(bmp.width.toDouble(), bmp.height.toDouble()),
                                        space = StoryAlignment.CANVAS,
                                        alignment = alignment(besides = null, edges = true),
                                    )
                                if ((settled.guides - guides).isNotEmpty() || (settled.lines - settledLines).isNotEmpty()) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                                guides = settled.guides
                                settledLines = settled.lines
                                onIntent(StoryIntent.SetPlacement(settled.place))
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (touched != null) {
                        if (!hasMoved) {
                            edit(touched)
                        } else if (isOverBin) {
                            onIntent(StoryIntent.RemoveSticker(touched.id))
                        }
                    } else if (!hasMoved && now.kind == SavedStory.Kind.Photo && now.photo != null) {
                        tapCanvas()
                    }
                    held = null
                    isOverBin = false
                    settledLines = emptySet()
                    guides = emptySet()
                }
            },
    ) {
        Picture(state, painter, writing, showsInk, clipLoop)
        if (state.kind == SavedStory.Kind.Game && state.game != null) GameArt(state.game)
        if (showsWords) Front(state, size)
        SnapGuides(settledLines, size)
        StickerActions(state.decor, painter, size, onIntent, onEdit)
        AnimatedVisibility(
            held != null,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
            enter = OnvoTheme.motion.appear,
            exit = OnvoTheme.motion.disappear,
        ) {
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = if (isOverBin) 1.25f else 1f
                        scaleY = scaleX
                    }.background(if (isOverBin) OnvoTheme.colors.danger else Color.Black.copy(alpha = 0.6f), OnvoShape.pill)
                    .padding(14.dp),
            ) { Icon(OnvoIcon.Trash, null, size = 22.dp, tint = Color.White) }
        }
    }
}

@Composable
private fun SnapGuides(
    lines: Set<StoryLine>,
    size: IntSize,
) {
    if (lines.isEmpty() || size == IntSize.Zero) return
    val scale = size.width / StoryPainter.WIDE
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize()) {
            for (line in lines) {
                when (line) {
                    is StoryLine.Vertical ->
                        Box(
                            Modifier
                                .offset { IntOffset((line.x * scale).roundToInt(), 0) }
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .background(OnvoColors.Lemon),
                        )
                    is StoryLine.Horizontal ->
                        Box(
                            Modifier
                                .offset { IntOffset(0, (line.y * scale).roundToInt()) }
                                .fillMaxWidth()
                                .height(1.5.dp)
                                .background(OnvoColors.Lemon),
                        )
                }
            }
        }
    }
}

@Composable
private fun Picture(
    state: StoryState,
    painter: StoryPainter,
    hidden: String?,
    showsInk: Boolean,
    clipLoop: StoryClipLoop?,
) {
    fun StoryDecor.shown() = if (showsInk) this else copy(ink = emptyList())
    val activeClip = state.clip.takeIf { state.kind == SavedStory.Kind.Photo }
    if (clipLoop != null) {
        LaunchedEffect(activeClip) { clipLoop.show(activeClip) }
        DisposableEffect(clipLoop) { onDispose { clipLoop.show(null) } }
    }

    Box(Modifier.fillMaxSize()) {
        // 1. Background / Photo base canvas
        Canvas(Modifier.fillMaxSize()) {
            with(painter) {
                when (state.kind) {
                    SavedStory.Kind.Game -> drawBackground(StoryBackground.Ink)
                    SavedStory.Kind.Text -> {
                        drawBackground(state.background)
                        drawDecor(state.textDecor.shown(), state.covers, hidden)
                    }
                    SavedStory.Kind.Photo -> {
                        val current = state.roll.current
                        val photo = state.photo
                        if (current == null || photo == null) {
                            drawBackground(StoryBackground.Ink)
                        } else {
                            drawPhoto(photo, state.behind, current.part, current.fits, current.place?.toDomain())
                            if (activeClip == null || clipLoop == null) {
                                drawDecor(current.decor.shown(), state.covers, hidden)
                            }
                        }
                    }
                }
            }
        }

        // 2. Live placed video surface over the photo poster when editing a video story
        if (activeClip != null && clipLoop != null && state.photo != null) {
            val bmp = state.photo
            val place = state.placement
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                    val density = LocalDensity.current
                    val space = StorySize(with(density) { maxWidth.toPx().toDouble() }, with(density) { maxHeight.toPx().toDouble() })
                    val photoSize = StorySize(bmp.width.toDouble(), bmp.height.toDouble())
                    val drawn = place.size(photoSize, space)
                    val center = place.center(space)
                    val covers = place.covers(space, photoSize)
                    val radiusDp =
                        if (covers) 0.dp else with(density) { (StoryFrameShape.radius(space) * min(1.0, place.scale)).toFloat().toDp() }
                    val drawnW = with(density) { drawn.width.toFloat().coerceAtLeast(1f).toDp() }
                    val drawnH = with(density) { drawn.height.toFloat().coerceAtLeast(1f).toDp() }
                    Box(
                        Modifier
                            .requiredSize(drawnW, drawnH)
                            .graphicsLayer {
                                translationX = (center.x - space.width / 2.0).toFloat()
                                translationY = (center.y - space.height / 2.0).toFloat()
                                rotationZ = (place.angle * 180.0 / PI).toFloat()
                            }.clip(RoundedCornerShape(radiusDp)),
                    ) {
                        RawVideoSurface(clipLoop.player, Modifier.fillMaxSize())
                    }
                }
            }
            // 3. Stickers & ink drawn on top of the playing video
            val current = state.roll.current
            if (current != null) {
                Canvas(Modifier.fillMaxSize()) {
                    with(painter) { drawDecor(current.decor.shown(), state.covers, hidden) }
                }
            }
        }

        if (state.kind == SavedStory.Kind.Photo && state.photo == null && (!state.isBlank || state.isReadingClip)) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner(size = 28.dp, color = Color.White) }
        }
    }
}

/** The card fills the story with its art. */
@Composable
private fun GameArt(ref: GameRef) {
    CoverBackdrop(ref.image, ref.title.orEmpty(), Modifier.fillMaxSize())
}

/** The words and the card lie where the viewer puts them. It is laid out like on a phone and made smaller. */
@Composable
private fun Front(
    state: StoryState,
    size: IntSize,
) {
    if (size == IntSize.Zero) return
    // Letters do not grow with the settings of this phone: others see them in their own size.
    val unit = Density(size.width / StoryPainter.WIDE, 1f)
    CompositionLocalProvider(LocalDensity provides unit) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.padding(horizontal = OnvoSpacing.page).padding(top = 22.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically,
            ) {
                Avatar(state.me?.avatarUrl, state.me?.name.orEmpty(), size = 34.dp)
                Label(state.me?.name.orEmpty(), color = Color.White)
            }
            Box(Modifier.weight(1f))
            val caption = state.caption.trim()
            val card =
                if (state.kind ==
                    SavedStory.Kind.Photo
                ) {
                    state.roll.current
                        ?.game
                        ?.ref
                } else {
                    state.game?.takeIf { state.kind == SavedStory.Kind.Game }
                }
            if (caption.isEmpty() && card == null) return@Column
            Column(
                Modifier
                    .fillMaxWidth()
                    .artScrim()
                    .padding(OnvoSpacing.page)
                    .padding(top = 48.dp, bottom = 8.dp),
                Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                if (caption.isNotEmpty()) {
                    val style = if (caption.length <= SHORT) OnvoTheme.type.title else OnvoTheme.type.body
                    Text(
                        caption,
                        style = style.copy(textDirection = TextDirection.Content),
                        color = Color.White,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (card != null) StoryGameCard(card)
            }
        }
    }
}

@Composable
private fun StoryGameCard(ref: GameRef) {
    Row(
        Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f), OnvoShape.card).padding(12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        GameCover(ref.image, ref.title.orEmpty(), Modifier.size(width = 108.dp, height = 61.dp), CoverAspect.Wide, OnvoRadius.lg)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                ref.title ?: tr("invite.as.game"),
                style = OnvoTheme.type.headline,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val line =
                when (ref.kind) {
                    GameShareKind.Room -> tr("invite.as.room")
                    GameShareKind.Invite -> tr("compose.game.invite")
                    GameShareKind.Game -> ref.creator?.let { "@$it" }.orEmpty()
                }
            if (line.isNotEmpty()) Label(line, style = OnvoTheme.type.meta, color = Color.White.copy(alpha = 0.72f))
        }
    }
}

/** A canvas says nothing to TalkBack, so every sticker has a place of its own there. */
@Composable
private fun StickerActions(
    decor: StoryDecor,
    painter: StoryPainter,
    size: IntSize,
    onIntent: (StoryIntent) -> Unit,
    onEdit: (Sticker) -> Unit,
) {
    if (size == IntSize.Zero) return
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val remove = tr("compose.sticker.remove")
    val larger = tr("compose.sticker.larger")
    val smaller = tr("compose.sticker.smaller")
    for (sticker in decor.stickers) {
        val own = painter.size(sticker, size.width.toFloat())
        val left = sticker.x * size.width - own.width / 2
        Box(
            Modifier
                .offset {
                    // The place on the picture does not turn around with the language.
                    IntOffset(
                        (if (isRtl) left + own.width - size.width else left).roundToInt(),
                        (sticker.y * size.height - own.height / 2).roundToInt(),
                    )
                }.size(with(density) { own.width.toDp() }, with(density) { own.height.toDp() })
                .semantics {
                    contentDescription = listOfNotNull(sticker.text, sticker.detail).joinToString(", ")
                    onClick {
                        onEdit(sticker)
                        true
                    }
                    customActions =
                        listOf(
                            CustomAccessibilityAction(remove) {
                                onIntent(StoryIntent.RemoveSticker(sticker.id))
                                true
                            },
                            CustomAccessibilityAction(larger) {
                                onIntent(StoryIntent.PutSticker(sticker.resized(1.25f)))
                                true
                            },
                            CustomAccessibilityAction(smaller) {
                                onIntent(StoryIntent.PutSticker(sticker.resized(0.8f)))
                                true
                            },
                        )
                },
        )
    }
}

/** Up to here a caption is a headline. */
private const val SHORT = 90
