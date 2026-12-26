package me.onvo.design.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/**
 * A glass menu that grows out of its anchor. Write it inside of the box that it belongs to, the way
 * of a `DropdownMenu`:
 *
 * ```kotlin
 * Box {
 *     IconButton(OnvoIcon.More, tr("common.more"), { isOpen = true })
 *     OnvoMenu(isOpen, { isOpen = false }, persistentListOf(MenuEntry(tr("post.copyLink"), OnvoIcon.Link) { … }))
 * }
 * ```
 *
 * It opens below the anchor at the side with more room, or above when there is none below. A tap on an
 * entry closes the menu first and then runs it.
 */
@Composable
fun OnvoMenu(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    items: List<MenuEntry>,
    header: String? = null,
) {
    var anchor by remember { mutableStateOf(Rect.Zero) }
    Layout(
        content = {},
        modifier =
            Modifier.onGloballyPositioned { own ->
                anchor = own.parentLayoutCoordinates?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
            },
    ) { _, _ -> layout(0, 0) {} }
    if (isOpen) MenuOverlay({ anchor }, onDismiss, items, header)
}

@Composable
internal fun MenuOverlay(
    anchor: () -> Rect,
    onDismiss: () -> Unit,
    items: List<MenuEntry>,
    header: String?,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    Overlay(OverlayLayer.Floating) { entry -> MenuSurface(entry, anchor, { dismiss() }, items, header) }
}

@Composable
private fun MenuSurface(
    entry: OverlayEntry,
    anchor: () -> Rect,
    onDismiss: () -> Unit,
    items: List<MenuEntry>,
    header: String?,
) {
    val reduceMotion = LocalReduceMotion.current
    val growth = remember { Animatable(0f) }
    LaunchedEffect(entry.isClosing) {
        growth.animateTo(if (entry.isClosing) 0f else 1f, if (reduceMotion) OnvoMotion.fade() else OnvoMotion.control())
        if (entry.isClosing) entry.onGone()
    }
    SystemBack(enabled = !entry.isClosing, onProgress = {}, onCancel = {}, onBack = onDismiss)
    val close = tr("common.close")
    var placement by remember { mutableStateOf(MenuPlacement(IntOffset.Zero, TransformOrigin.Center)) }
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .then(
                if (entry.isClosing) {
                    Modifier
                } else {
                    Modifier
                        .pointerInput(Unit) { detectTapGestures(onPress = { onDismiss() }) }
                        .semantics {
                            contentDescription = close
                            onClick {
                                onDismiss()
                                true
                            }
                        }
                },
            ).windowInsetsPadding(WindowInsets.safeDrawing)
            .onGloballyPositioned { origin = it.positionInRoot().let { at -> IntOffset(at.x.roundToInt(), at.y.roundToInt()) } },
    ) {
        Layout(
            content = {
                MenuList(
                    items = items,
                    header = header,
                    onPick = { item ->
                        onDismiss()
                        item.onClick()
                    },
                    scroll = rememberScrollState(),
                    modifier =
                        Modifier
                            .graphicsLayer {
                                val shown = growth.value
                                alpha = (shown * 1.6f).coerceIn(0f, 1f)
                                if (!reduceMotion) {
                                    scaleX = 0.4f + 0.6f * shown
                                    scaleY = 0.4f + 0.6f * shown
                                }
                                val room = ShadowRoom.toPx()
                                transformOrigin =
                                    TransformOrigin(
                                        (room + placement.origin.pivotFractionX * (size.width - 2 * room)) / size.width,
                                        (room + placement.origin.pivotFractionY * (size.height - 2 * room)) / size.height,
                                    )
                            }.padding(ShadowRoom),
                )
            },
        ) { measurables, constraints ->
            val margin = 8.dp.roundToPx()
            val room = ShadowRoom.roundToPx()
            val menu =
                measurables.single().measure(
                    Constraints(
                        maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0) + 2 * room,
                        maxHeight = (constraints.maxHeight - 2 * margin).coerceAtLeast(0) + 2 * room,
                    ),
                )
            placement =
                placeMenu(
                    anchor = anchor().translate(-origin.x.toFloat(), -origin.y.toFloat()),
                    menu = IntSize(menu.width - 2 * room, menu.height - 2 * room),
                    screen = IntSize(constraints.maxWidth, constraints.maxHeight),
                    margin = margin,
                    gap = 8.dp.roundToPx(),
                    isRtl = layoutDirection == LayoutDirection.Rtl,
                )
            layout(constraints.maxWidth, constraints.maxHeight) { menu.place(placement.offset - IntOffset(room, room)) }
        }
    }
}

/** A layer that fades cuts off what lies outside of it, so the shadow of the menu gets room inside. */
private val ShadowRoom = 28.dp

internal data class MenuPlacement(
    val offset: IntOffset,
    val origin: TransformOrigin,
)

/** Below the anchor if it fits, else above, else where there is room. Never outside of the screen. */
internal fun placeMenu(
    anchor: Rect,
    menu: IntSize,
    screen: IntSize,
    margin: Int,
    gap: Int,
    isRtl: Boolean,
): MenuPlacement {
    val center = anchor.center.x
    // An anchor at one side gets the menu that side's edges line up with.
    val alignsLeft = if (anchor.width > screen.width * 0.6f) !isRtl else center < screen.width / 2f
    val wantedX = if (alignsLeft) anchor.left else anchor.right - menu.width
    val x = wantedX.roundToInt().coerceIn(margin, (screen.width - margin - menu.width).coerceAtLeast(margin))
    val below = anchor.bottom + gap
    val above = anchor.top - gap - menu.height
    val y =
        when {
            below + menu.height <= screen.height - margin -> below
            above >= margin -> above
            else -> (screen.height - margin - menu.height).toFloat()
        }.roundToInt().coerceAtLeast(margin)
    val origin =
        TransformOrigin(
            pivotFractionX = if (menu.width == 0) 0.5f else ((center - x) / menu.width).coerceIn(0f, 1f),
            pivotFractionY = if (menu.height == 0) 0f else ((anchor.center.y - y) / menu.height).coerceIn(0f, 1f),
        )
    return MenuPlacement(IntOffset(x, y), origin)
}

@Composable
internal fun MenuList(
    items: List<MenuEntry>,
    header: String?,
    onPick: (MenuEntry) -> Unit,
    scroll: ScrollState,
    modifier: Modifier,
) {
    val hasChecks = items.any { it.isChecked != null }
    Column(
        modifier
            .width(IntrinsicSize.Max)
            .widthIn(min = 220.dp, max = 320.dp)
            .glass(shape = OnvoShape.card)
            // Touches between the entries must not close the menu.
            .pointerInput(Unit) { detectTapGestures {} }
            .focusGroup()
            .semantics { isTraversalGroup = true }
            .verticalScroll(scroll)
            .padding(vertical = 8.dp),
    ) {
        if (header != null) {
            Text(
                text = header,
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        for ((index, item) in items.withIndex()) {
            if (item.startsSection && index > 0) {
                Box(
                    Modifier
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(OnvoTheme.colors.text.copy(alpha = 0.12f)),
                )
            }
            MenuRow(item, hasChecks) { onPick(item) }
        }
    }
}

@Composable
internal fun MenuRow(
    item: MenuEntry,
    hasChecks: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val color = if (item.isDestructive) colors.danger else colors.text
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .pressable(
                onClick = onClick,
                enabled = item.isEnabled,
                role = if (item.isChecked != null) Role.Checkbox else Role.Button,
                scale = 1f,
                interactionSource = interactions,
            ).semantics { item.isChecked?.let { toggleableState = ToggleableState(it) } }
            .background(if (isPressed) colors.text.copy(alpha = 0.10f) else colors.text.copy(alpha = 0f), OnvoShape.xl)
            .alpha(if (item.isEnabled) 1f else DisabledAlpha)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.icon != null) Icon(item.icon, null, size = 21.dp, tint = color)
        Column(Modifier.weight(1f)) {
            Text(item.title, style = OnvoTheme.type.callout, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.detail != null) Text(item.detail, style = OnvoTheme.type.meta, color = colors.textSecondary)
        }
        if (hasChecks) {
            Icon(
                OnvoIcon.Check,
                null,
                Modifier.alpha(
                    if (item.isChecked ==
                        true
                    ) {
                        1f
                    } else {
                        0f
                    },
                ),
                size = 20.dp,
                tint = colors.accent,
            )
        }
    }
}
