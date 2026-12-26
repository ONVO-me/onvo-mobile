package me.onvo.design.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme

/** How a sheet covers the screen. */
enum class SheetStyle {
    /** Grows with its content, up to the top. */
    Fitted,

    /** Starts at half height and can be pulled up. */
    Half,

    /** Almost the whole screen. */
    Tall,

    /** Everything, without a handle and without a swipe to close: the composer. */
    Cover,

    /**
     * Everything, and nothing is drawn or moved around the content. It comes and goes in its own way with the
     * help of [LocalStage]: the story viewer, which grows out of a ring.
     */
    Stage,
}

/** Closes the sheet around the current content. Null outside of a sheet. [SheetHeader] uses it. */
val LocalSheetDismiss = compositionLocalOf<(() -> Unit)?> { null }

/**
 * A sheet from the bottom. It is open as long as it is in the composition:
 *
 * ```kotlin
 * if (state.isChoosing) OnvoSheet(onDismiss = { onIntent(Intent.StopChoosing) }) {
 *     SheetHeader(tr("rooms.create.title"))
 *     …
 * }
 * ```
 *
 * [onDismiss] asks to close it: a swipe, the back gesture, a tap beside it. When the caller keeps it open,
 * for example to ask about unsaved text, the sheet comes back up. A [canDismiss] of false never asks.
 *
 * The content keeps clear of the keyboard and the navigation bar by itself, except in a [SheetStyle.Cover].
 */
@Composable
fun OnvoSheet(
    onDismiss: () -> Unit,
    style: SheetStyle = SheetStyle.Fitted,
    canDismiss: Boolean = true,
    containerColor: Color = OnvoTheme.colors.sheet,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    Overlay(OverlayLayer.Page) { entry ->
        if (style == SheetStyle.Stage) {
            StageSurface(entry, { dismiss() }, canDismiss, content)
        } else {
            SheetSurface(entry, { dismiss() }, style, canDismiss, containerColor, content)
        }
    }
}

@Composable
private fun SheetSurface(
    entry: OverlayEntry,
    onDismiss: () -> Unit,
    style: SheetStyle,
    canDismiss: Boolean,
    containerColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val state = remember { SheetState(scope, style, reduceMotion) }
    state.askToClose = onDismiss
    state.isStillWanted = { !entry.isClosing }
    LaunchedEffect(entry.isClosing) {
        if (entry.isClosing) {
            state.hide()
            entry.onGone()
        }
    }
    SystemBack(
        enabled = !entry.isClosing,
        onProgress = { if (canDismiss) state.backProgress = it },
        onCancel = { state.cancelBack() },
        onBack = { if (canDismiss) state.requestClose() else state.cancelBack() },
    )
    val density = LocalDensity.current
    val imeHeight = WindowInsets.ime.getBottom(density)
    LaunchedEffect(imeHeight > 0) { if (imeHeight > 0) state.expand() }

    val isCover = style == SheetStyle.Cover
    val close = tr("common.close")
    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = state.visibility }
                .background(Color.Black.copy(alpha = if (OnvoTheme.colors.isDark) 0.62f else 0.42f))
                .pointerInput(canDismiss) { detectTapGestures { if (canDismiss) state.requestClose() } }
                .semantics {
                    if (canDismiss) {
                        contentDescription = close
                        onClick {
                            state.requestClose()
                            true
                        }
                    }
                },
        )
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (isCover) {
                        Modifier
                    } else {
                        Modifier
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                                ),
                            ).padding(top = 10.dp)
                    },
                ).onSizeChanged { state.onContainer(it.height.toFloat()) },
            // A half sheet is as high as what is visible of it, so it hangs from its upper edge.
            contentAlignment = if (style == SheetStyle.Half) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            val shape = if (isCover) RectangleShape else OnvoShape.sheet
            Column(
                Modifier
                    .then(if (isCover) Modifier else Modifier.widthIn(max = OnvoSize.readable))
                    .fillMaxWidth()
                    .then(
                        when (style) {
                            SheetStyle.Fitted -> Modifier
                            SheetStyle.Half -> Modifier.heightIn(max = with(density) { state.viewport.toDp() }).fillMaxHeight()
                            SheetStyle.Tall, SheetStyle.Cover, SheetStyle.Stage -> Modifier.fillMaxHeight()
                        },
                    ).onSizeChanged { state.onSheet(it.height.toFloat()) }
                    .graphicsLayer {
                        translationY = state.translation
                        alpha = state.opacity
                        val shrink = 1f - 0.08f * state.backProgress
                        scaleX = shrink
                        scaleY = shrink
                    }.clip(shape)
                    .background(containerColor)
                    // Touches on the sheet do not reach the scrim.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .then(
                        if (isCover) {
                            Modifier
                        } else {
                            Modifier
                                .nestedScroll(state.nestedScroll)
                                .draggable(
                                    state = rememberDraggableState { state.drag(it) },
                                    orientation = Orientation.Vertical,
                                    onDragStopped = { state.settle(it, canDismiss) },
                                ).windowInsetsPadding(
                                    WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom),
                                )
                        },
                    ).focusGroup()
                    .semantics {
                        isTraversalGroup = true
                        if (canDismiss) {
                            dismiss {
                                state.requestClose()
                                true
                            }
                        }
                    },
            ) {
                CompositionLocalProvider(
                    LocalSheetDismiss provides { state.requestClose() },
                    LocalBottomInset provides if (isCover) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp,
                ) {
                    if (!isCover) SheetHandle(Modifier.align(Alignment.CenterHorizontally))
                    content()
                }
            }
        }
    }
}

@Composable
private fun SheetHandle(modifier: Modifier) {
    Box(
        modifier
            .padding(top = 8.dp)
            .size(width = 36.dp, height = 5.dp)
            .background(OnvoTheme.colors.text.copy(alpha = 0.18f), OnvoShape.pill),
    )
}
