package me.onvo.design.controls

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.design.glass.glass
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The current message of [center] below the status bar. [OnvoSheetHost] contains one. */
@Composable
fun BoxScope.ToastHost(center: ToastCenter) {
    val haptics = rememberHaptics()
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(center, center.schedule) {
        val left = center.timeLeft() ?: return@LaunchedEffect
        delay(left)
        center.advance()
    }
    // Successes stay silent: the screen that did the work gives its own feedback.
    LaunchedEffect(center.current?.id) {
        if (center.current?.style == Toast.Style.Error) haptics.failure()
    }
    AnimatedContent(
        targetState = center.current,
        modifier =
            Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        transitionSpec = {
            val enter = fadeIn(OnvoMotion.fade())
            val exit = fadeOut(OnvoMotion.fade())
            val size =
                SizeTransform(clip = false) { _, _ ->
                    androidx.compose.animation.core
                        .snap()
                }
            if (reduceMotion) {
                (enter togetherWith exit).using(size)
            } else {
                (
                    enter + slideInVertically(OnvoMotion.layout()) { -it * 3 / 2 } togetherWith
                        exit + slideOutVertically(OnvoMotion.layout()) { -it * 3 / 2 }
                ).using(size)
            }
        },
        contentAlignment = Alignment.TopCenter,
        contentKey = { it?.id },
        label = "toast",
    ) { toast ->
        if (toast != null) ToastView(toast, center)
    }
}

@Composable
private fun ToastView(
    toast: Toast,
    center: ToastCenter,
) {
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val density = LocalDensity.current
    // Large text and a button do not fit next to each other.
    val isStacked = density.fontScale > 1.3f
    val threshold = with(density) { 36.dp.toPx() }
    Row(
        Modifier
            // The lower room is for the shadow while the message fades.
            .padding(start = OnvoSpacing.page, end = OnvoSpacing.page, top = OnvoSpacing.xs, bottom = 28.dp)
            .widthIn(max = 460.dp)
            .graphicsLayer { translationY = drag.value }
            .draggable(
                state =
                    rememberDraggableState { delta ->
                        // It follows the finger up and only gives a little on the way down.
                        scope.launch { drag.snapTo(drag.value + if (drag.value + delta < 0) delta else delta / 6) }
                    },
                orientation = Orientation.Vertical,
                onDragStarted = { center.hold() },
                onDragStopped = { velocity ->
                    if (drag.value + velocity * 0.15f < -threshold) {
                        center.dismiss(toast.id)
                    } else {
                        center.release()
                        scope.launch { drag.animateTo(0f, OnvoMotion.control()) }
                    }
                },
            ).glass(shape = OnvoShape.card)
            .heightIn(min = 48.dp)
            .padding(
                start = 14.dp,
                end = if (toast.action == null || isStacked) 18.dp else 7.dp,
                top = if (isStacked) 14.dp else 7.dp,
                bottom = if (isStacked) 14.dp else 7.dp,
            ).semantics {
                liveRegion = if (toast.style == Toast.Style.Error) LiveRegionMode.Assertive else LiveRegionMode.Polite
                dismiss {
                    center.dismiss(toast.id)
                    true
                }
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToastMark(toast)
        if (isStacked) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ToastTexts(toast, Modifier, titleLines = 4, detailLines = 3)
                ToastButton(toast, center)
            }
        } else {
            ToastTexts(toast, Modifier.weight(1f, fill = false), titleLines = 2, detailLines = 1)
            ToastButton(toast, center)
        }
    }
}

@Composable
private fun RowScope.ToastMark(toast: Toast) {
    val icon =
        toast.icon ?: when (toast.style) {
            Toast.Style.Error -> OnvoIcon.Alert
            Toast.Style.Success -> OnvoIcon.CheckCircle
            Toast.Style.Info -> null
        }
    val colors = OnvoTheme.colors
    when {
        icon != null ->
            Icon(
                icon = icon,
                label = null,
                isSolid = true,
                size = 22.dp,
                tint = if (toast.style == Toast.Style.Error) colors.danger else colors.accent,
            )

        toast.progress != null -> Spinner(size = 20.dp, color = colors.text)
    }
}

@Composable
private fun ToastTexts(
    toast: Toast,
    modifier: Modifier,
    titleLines: Int,
    detailLines: Int,
) {
    val colors = OnvoTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(toast.title, style = OnvoTheme.type.label, color = colors.text, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
        if (toast.detail != null) {
            Text(
                text = toast.detail,
                style = OnvoTheme.type.meta,
                color = colors.textSecondary,
                maxLines = detailLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val fraction = toast.progress?.fraction
        if (fraction != null) {
            val shown by animateFloatAsState(fraction, OnvoMotion.layout(), label = "progress")
            Box(
                Modifier
                    .padding(top = 6.dp, bottom = 4.dp)
                    .widthIn(min = 180.dp)
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(OnvoShape.pill)
                    .background(colors.text.copy(alpha = 0.16f))
                    .drawBehind {
                        val width = size.width * shown
                        val left = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - width else 0f
                        drawRect(
                            color = colors.accent,
                            topLeft =
                                androidx.compose.ui.geometry
                                    .Offset(left, 0f),
                            size =
                                androidx.compose.ui.geometry
                                    .Size(width, size.height),
                        )
                    },
            )
        }
    }
}

/** Solid, because glass does not go on glass. */
@Composable
private fun ToastButton(
    toast: Toast,
    center: ToastCenter,
) {
    val action = toast.action ?: return
    OnvoButton(
        title = action.title,
        onClick = {
            center.dismiss(toast.id)
            action.perform()
        },
        kind = ButtonKind.Inverse,
        size = ButtonSize.Small,
    )
}
