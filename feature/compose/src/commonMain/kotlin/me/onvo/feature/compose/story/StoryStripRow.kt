package me.onvo.feature.compose.story

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** The photos in the order they will play. Holding one picks it up. */
@Composable
internal fun StoryStripRow(
    roll: StoryRoll,
    arriving: Int,
    canAdd: Boolean,
    path: (String) -> String,
    onIntent: (StoryIntent) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPlans: (() -> Unit)? = null,
) {
    val strip = StoryStrip(roll.count, LocalLayoutDirection.current == LayoutDirection.Rtl)
    var held by remember { mutableStateOf<String?>(null) }
    var heldLeft by remember { mutableFloatStateOf(0f) }
    Row(
        modifier.horizontalScroll(rememberScrollState(), enabled = held == null).padding(vertical = 4.dp),
        Arrangement.spacedBy(StoryStrip.SPACING.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(strip.width.dp, StoryStrip.THUMB_HEIGHT.dp)) {
            for ((place, photo) in roll.photos.withIndex()) {
                key(photo.id) {
                    val isHeld = held == photo.id
                    val rest by animateFloatAsState(strip.left(place), OnvoTheme.motion.control(), label = "place")
                    Thumb(
                        photo = photo,
                        place = place,
                        count = roll.count,
                        isSelected = photo.id == roll.selected,
                        path = path(photo.id),
                        strip = strip,
                        onIntent = onIntent,
                        onHold = { start ->
                            held = if (start) photo.id else null
                            heldLeft = strip.left(place)
                        },
                        onDrag = { by ->
                            heldLeft = strip.held(heldLeft + by)
                            val target = strip.place(heldLeft)
                            if (target != place) onIntent(StoryIntent.MovePhoto(photo.id, target))
                        },
                        modifier =
                            Modifier
                                .align(Alignment.TopStart)
                                .zIndex(if (isHeld) 1f else 0f)
                                .graphicsLayer {
                                    // From the left edge in every language, like the finger.
                                    val left = if (isHeld) heldLeft else rest
                                    translationX =
                                        if (strip.isRightToLeft) {
                                            -(strip.width - StoryStrip.THUMB_WIDTH - left).dp.toPx()
                                        } else {
                                            left.dp
                                                .toPx()
                                        }
                                    scaleX = if (isHeld) 1.08f else 1f
                                    scaleY = scaleX
                                },
                    )
                }
            }
        }
        repeat(arriving) {
            Box(
                Modifier.size(StoryStrip.THUMB_WIDTH.dp, StoryStrip.THUMB_HEIGHT.dp).background(OnvoTheme.colors.fill, OnvoShape.md),
                Alignment.Center,
            ) {
                Spinner(size = 18.dp)
            }
        }
        if (canAdd || onOpenPlans != null) {
            val label = tr("stories.composer.addPhotos")
            val action = if (canAdd) onAdd else onOpenPlans!!
            Box(
                Modifier
                    .pressable(action, shape = OnvoShape.md)
                    .semantics { contentDescription = label }
                    .size(StoryStrip.THUMB_WIDTH.dp, StoryStrip.THUMB_HEIGHT.dp)
                    .background(OnvoTheme.colors.fill, OnvoShape.md),
                Alignment.Center,
            ) { Icon(OnvoIcon.Plus, null, size = 22.dp) }
        }
    }
}

@Composable
private fun Thumb(
    photo: StoryPhoto,
    place: Int,
    count: Int,
    isSelected: Boolean,
    path: String,
    strip: StoryStrip,
    onIntent: (StoryIntent) -> Unit,
    onHold: (Boolean) -> Unit,
    onDrag: (Float) -> Unit,
    modifier: Modifier,
) {
    val haptics = rememberHaptics()
    val says = tr("stories.composer.photoPosition", "n" to place + 1, "total" to count)
    val earlier = tr("stories.composer.moveEarlier")
    val later = tr("stories.composer.moveLater")
    val remove = tr("stories.composer.removePhoto")
    val hold by rememberUpdatedState(onHold)
    val drag by rememberUpdatedState(onDrag)
    Box(
        modifier
            .size(StoryStrip.THUMB_WIDTH.dp, StoryStrip.THUMB_HEIGHT.dp)
            .pointerInput(photo.id, strip.count) {
                if (strip.count < 2) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        haptics.thud()
                        hold(true)
                    },
                    onDragEnd = { hold(false) },
                    onDragCancel = { hold(false) },
                ) { change, amount ->
                    change.consume()
                    drag(amount.x.toDp().value)
                }
            }.pressable({ onIntent(StoryIntent.SelectPhoto(photo.id)) }, shape = OnvoShape.md)
            .semantics {
                contentDescription = says
                selected = isSelected
                customActions =
                    listOfNotNull(
                        CustomAccessibilityAction(earlier) {
                            onIntent(StoryIntent.MovePhoto(photo.id, place - 1))
                            true
                        }.takeIf { place > 0 },
                        CustomAccessibilityAction(later) {
                            onIntent(StoryIntent.MovePhoto(photo.id, place + 1))
                            true
                        }.takeIf { place < count - 1 },
                        CustomAccessibilityAction(remove) {
                            onIntent(StoryIntent.RemovePhoto(photo.id))
                            true
                        },
                    )
            }.clip(OnvoShape.md)
            .background(OnvoTheme.colors.fill)
            .then(if (isSelected) Modifier.border(2.5.dp, OnvoTheme.colors.ring, OnvoShape.md) else Modifier),
    ) {
        AsyncImage(path, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        if (isSelected && count > 1) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .pressable({ onIntent(StoryIntent.RemovePhoto(photo.id)) }, shape = OnvoShape.pill)
                    .background(Color.Black.copy(alpha = 0.62f), OnvoShape.pill)
                    .padding(5.dp),
            ) { Icon(OnvoIcon.Close, remove, size = 11.dp, tint = Color.White) }
        }
        if (photo.left < 0) {
            Box(Modifier.align(Alignment.BottomCenter).padding(6.dp)) {
                Icon(OnvoIcon.Alert, tr("stories.composer.tooLong"), size = 16.dp, tint = OnvoTheme.colors.danger)
            }
        }
    }
}
