package me.onvo.ui.feature.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.launch
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.PlatformThemeAppearance

/**
 * Resolves the high-resolution avatar URL for full-screen viewing.
 * Prefers server-provided [urlLarge]; otherwise derives `/profile_large/` from the last
 * `/profile/` segment in [url] so cached DTOs and legacy URLs still show crisp imagery.
 */
internal fun resolveLargeAvatarUrl(
    url: String?,
    urlLarge: String?,
): String? {
    if (!urlLarge.isNullOrBlank()) return urlLarge
    if (url.isNullOrBlank()) return null
    val marker = "/profile/"
    val index = url.lastIndexOf(marker)
    if (index < 0) return null
    return url.substring(0, index) + "/profile_large/" + url.substring(index + marker.length)
}

/**
 * Full-screen profile photo viewer (iOS `AvatarViewer` parity + gesture bug fix).
 *
 * Uses ONE unified `pointerInput` for pinch-zoom (persists zoom across releases, double-tap
 * toggles/resets zoom) and drag-down dismiss (only active when `scale == 1`).
 */
@Composable
fun AvatarViewer(
    url: String?,
    name: String,
    onDismiss: () -> Unit,
    urlLarge: String? = null,
) {
    val bigUrl = remember(url, urlLarge) { resolveLargeAvatarUrl(url, urlLarge) }
    val density = LocalDensity.current
    val avatarSizeDp = 300.dp
    val avatarSizePx = with(density) { avatarSizeDp.toPx() }
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dimDistancePx = with(density) { 400.dp.toPx() }

    val scale = remember { Animatable(1f) }
    val panOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dragY = remember { Animatable(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = imageViewerDialogProperties(),
    ) {
        PlatformThemeAppearance(dark = true)

        val backdropAlpha = (1f - (dragY.value / dimDistancePx)).coerceIn(0f, 1f)

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = backdropAlpha))
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(avatarSizePx, dismissThresholdPx) {
                        var lastTapTimeMs = 0L
                        var lastTapPos = Offset.Zero
                        val touchSlop = viewConfiguration.touchSlop
                        val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
                        val doubleTapSlop = touchSlop * 3f

                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            var isPinching = false
                            var isPanning = false
                            var isDismissDragging = false
                            var totalDelta = Offset.Zero
                            var pointerMoved = false
                            var multiTouchSeen = false

                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()

                                if (pressedCount >= 2 || (isPinching && zoomChange != 1f)) {
                                    multiTouchSeen = true
                                    isPinching = true
                                    isDismissDragging = false
                                    if (dragY.value != 0f) {
                                        scope.launch { dragY.snapTo(0f) }
                                    }
                                    val nextScale = (scale.value * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                                    scope.launch { scale.snapTo(nextScale) }
                                    if (nextScale > ZOOMED_EPSILON) {
                                        val maxPan = avatarSizePx * (nextScale - 1f) / 2f
                                        val nextOffset =
                                            Offset(
                                                x = (panOffset.value.x + panChange.x).coerceIn(-maxPan, maxPan),
                                                y = (panOffset.value.y + panChange.y).coerceIn(-maxPan, maxPan),
                                            )
                                        scope.launch { panOffset.snapTo(nextOffset) }
                                    } else {
                                        scope.launch { panOffset.snapTo(Offset.Zero) }
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (pressedCount == 1 && !multiTouchSeen) {
                                    totalDelta += panChange
                                    val dist = hypot(totalDelta.x, totalDelta.y)
                                    if (dist > touchSlop) {
                                        pointerMoved = true
                                    }
                                    if (scale.value > ZOOMED_EPSILON) {
                                        // Zoomed: pan image within bounds, never drag-dismiss.
                                        if (pointerMoved) {
                                            isPanning = true
                                            val maxPan = avatarSizePx * (scale.value - 1f) / 2f
                                            val nextOffset =
                                                Offset(
                                                    x = (panOffset.value.x + panChange.x).coerceIn(-maxPan, maxPan),
                                                    y = (panOffset.value.y + panChange.y).coerceIn(-maxPan, maxPan),
                                                )
                                            scope.launch { panOffset.snapTo(nextOffset) }
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    } else if (pointerMoved) {
                                        // Unzoomed (scale == 1): vertical drag-down dismisses.
                                        if (!isDismissDragging && totalDelta.y > 0f && totalDelta.y >= abs(totalDelta.x)) {
                                            isDismissDragging = true
                                        }
                                        if (isDismissDragging) {
                                            val nextDragY = (dragY.value + panChange.y).coerceAtLeast(0f)
                                            scope.launch { dragY.snapTo(nextDragY) }
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            when {
                                isPinching -> {
                                    // Stay zoomed on release; only settle to 1f when effectively unzoomed.
                                    if (scale.value < SNAP_RESET_SCALE) {
                                        scope.launch {
                                            scale.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                        scope.launch {
                                            panOffset.animateTo(Offset.Zero, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                    }
                                }
                                isDismissDragging -> {
                                    if (dragY.value > dismissThresholdPx) {
                                        onDismiss()
                                    } else {
                                        scope.launch {
                                            dragY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                    }
                                }
                                !pointerMoved && !multiTouchSeen && !isPanning -> {
                                    val now = firstDown.uptimeMillis
                                    val tapPos = firstDown.position
                                    val isDoubleTap =
                                        (now - lastTapTimeMs) <= doubleTapTimeout &&
                                            hypot(tapPos.x - lastTapPos.x, tapPos.y - lastTapPos.y) <= doubleTapSlop

                                    if (isDoubleTap) {
                                        lastTapTimeMs = 0L
                                        val targetScale = if (scale.value > ZOOMED_EPSILON) 1f else DOUBLE_TAP_SCALE
                                        scope.launch {
                                            scale.animateTo(targetScale, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                        scope.launch {
                                            panOffset.animateTo(Offset.Zero, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                    } else {
                                        lastTapTimeMs = now
                                        lastTapPos = tapPos
                                        // Tapping the dark backdrop outside the avatar circle dismisses when unzoomed.
                                        if (scale.value <= ZOOMED_EPSILON && viewportSize.width > 0 && viewportSize.height > 0) {
                                            val centerX = viewportSize.width / 2f
                                            val centerY = viewportSize.height / 2f
                                            val distanceFromCenter = hypot(tapPos.x - centerX, tapPos.y - centerY)
                                            if (distanceFromCenter > avatarSizePx / 2f) {
                                                onDismiss()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            Avatar(
                url = bigUrl ?: url,
                name = name,
                size = avatarSizeDp,
                fallbackUrl = if (bigUrl == null) null else url,
                modifier =
                    Modifier.graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        translationX = panOffset.value.x
                        translationY = panOffset.value.y + dragY.value
                    },
            )

            // Top-trailing close button (matches iOS 36pt black@0.4 circle with 16pt bold white xmark).
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(OnvoSpacing.lg)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.4f))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = tr("common.close"),
                            onClick = onDismiss,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = tr("common.close"),
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 4f
private const val DOUBLE_TAP_SCALE = 2f
private const val ZOOMED_EPSILON = 1.01f
private const val SNAP_RESET_SCALE = 1.04f
