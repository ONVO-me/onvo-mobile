package me.onvo.design.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import me.onvo.design.glass.ScreenEdge
import me.onvo.design.glass.glass
import me.onvo.design.glass.softEdge
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

@Immutable
data class TabItem(
    val title: String,
    val icon: OnvoIcon,
    val badge: Int = 0,
    /** Ink on a lemon pill: the one main action of the bar. */
    val isAction: Boolean = false,
    /** Replaces the icon, for the picture of the account. It is drawn in a circle of 27 dp. */
    val avatar: (@Composable () -> Unit)? = null,
)

/**
 * The floating bar of the app. The lens under the open tab slides to the next one and follows a finger
 * that is dragged along the bar.
 *
 * Put it at the bottom center of the shell, over content marked as a glass source. It keeps clear of the
 * system bar by itself.
 *
 * @param onSelect also runs for the open tab, which goes back to its first screen.
 * @param accessory a capsule above the bar for the running game or song.
 * @param state makes the bar smaller while the content scrolls down.
 */
@Composable
fun GlassTabBar(
    items: List<TabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    state: TabBarState = rememberTabBarState(),
    accessory: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    // The bar cannot grow with the text. TalkBack and the large titles help instead.
    val barDensity = remember(density) { Density(density.density, density.fontScale.coerceAtMost(1.15f)) }
    Box(modifier.fillMaxWidth(), Alignment.BottomCenter) {
        // The page dissolves behind the bar, so that no half words stand next to it.
        Box(Modifier.matchParentSize().softEdge(ScreenEdge.Bottom, strength = 0.8f))
        Column(
            Modifier
                .padding(top = OnvoSpacing.xl)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = OnvoSpacing.lg)
                .padding(bottom = OnvoSpacing.sm)
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            if (accessory != null) {
                Box(Modifier.fillMaxWidth().glass(isInteractive = true).heightIn(min = 52.dp)) { accessory() }
            }
            CompositionLocalProvider(LocalDensity provides barDensity) { Tabs(items, selected, onSelect, state) }
        }
    }
}

@Composable
private fun Tabs(
    items: List<TabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    state: TabBarState,
) {
    val colors = OnvoTheme.colors
    val haptics = rememberHaptics()
    val reduceMotion = LocalReduceMotion.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val select by rememberUpdatedState(onSelect)
    val open by rememberUpdatedState(selected)
    val lens = remember { Animatable(selected.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    val lift = animateFloatAsState(if (isDragging) 1f else 0f, OnvoMotion.control(), label = "lift")
    val collapse = animateFloatAsState(if (state.isMinimized) 1f else 0f, OnvoMotion.layout(), label = "collapse")
    LaunchedEffect(selected) {
        if (!isDragging) {
            if (reduceMotion) lens.snapTo(selected.toFloat()) else lens.animateTo(selected.toFloat(), OnvoMotion.layout())
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .glass()
            .layout { measurable, constraints ->
                val height = (64.dp - 14.dp * collapse.value).roundToPx()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(0, 0) }
            }.semantics { isTraversalGroup = true }
            .pointerInput(items.size, isRtl) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start =
                        awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            ?: return@awaitEachGesture

                    fun place(x: Float): Float {
                        val inset = LensInset.toPx()
                        val along = if (isRtl) size.width - x else x
                        val slot = (size.width - 2 * inset) / items.size
                        return ((along - inset) / slot - 0.5f).coerceIn(0f, items.lastIndex.toFloat())
                    }
                    isDragging = true
                    var nearest = lens.value.roundToInt()

                    fun follow(x: Float) {
                        val target = place(x)
                        scope.launch { lens.snapTo(target) }
                        if (target.roundToInt() != nearest) {
                            nearest = target.roundToInt()
                            haptics.select()
                        }
                    }
                    follow(start.position.x)
                    val finished =
                        horizontalDrag(start.id) { change ->
                            if (change.positionChange() != Offset.Zero) change.consume()
                            follow(change.position.x)
                        }
                    isDragging = false
                    val target = if (finished) nearest else open
                    scope.launch { lens.animateTo(target.toFloat(), OnvoMotion.control()) }
                    if (target != open) select(target)
                }
            }.drawBehind {
                val inset = LensInset.toPx()
                val slot = (size.width - 2 * inset) / items.size
                val grow = 3.dp.toPx() * lift.value
                val along = inset + lens.value * slot
                val left = if (isRtl) size.width - along - slot else along
                val box = Size(slot + 2 * grow, size.height - 2 * inset + 2 * grow)
                drawRoundRect(
                    color = colors.text.copy(alpha = 0.10f + 0.05f * lift.value),
                    topLeft = Offset(left - grow, inset - grow),
                    size = box,
                    cornerRadius = CornerRadius(box.height / 2),
                )
            }.padding(horizontal = LensInset),
    ) {
        for ((index, item) in items.withIndex()) {
            Tab(
                item = item,
                isOpen = index == selected,
                collapse = { collapse.value },
                focus = { (1f - abs(lens.value - index)).coerceIn(0f, 1f) * lift.value },
                onClick = {
                    haptics.select()
                    onSelect(index)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private val LensInset = 4.dp

@Composable
private fun Tab(
    item: TabItem,
    isOpen: Boolean,
    collapse: () -> Float,
    /** How much the lens is over this tab while it is dragged. */
    focus: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier
            .fillMaxHeight()
            .pressScale(interactions, 0.92f)
            .focusRing(interactions, OnvoShape.pill)
            .selectable(isOpen, interactions, indication = null, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = item.title
                if (item.badge > 0) stateDescription = item.badge.toString()
            },
    ) {
        val tint = if (isOpen) colors.accent else colors.text
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                val scale = 1f + 0.12f * focus()
                scaleX = scale
                scaleY = scale
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(width = 46.dp, height = 30.dp), contentAlignment = Alignment.Center) {
                when {
                    item.isAction ->
                        Box(
                            Modifier.fillMaxSize().background(colors.action, OnvoShape.pill),
                            contentAlignment = Alignment.Center,
                        ) { Icon(item.icon, null, isSolid = isOpen, size = 21.dp, tint = colors.onAction) }

                    item.avatar != null ->
                        Box(
                            Modifier
                                .size(27.dp)
                                .then(if (isOpen) Modifier.border(1.5.dp, tint, OnvoShape.pill).padding(3.dp) else Modifier)
                                .clip(OnvoShape.pill),
                        ) { item.avatar.invoke() }

                    else -> Icon(item.icon, null, isSolid = isOpen, size = 25.dp, tint = tint)
                }
                CornerBadge(item.badge, 25.dp)
            }
            Text(
                text = item.title,
                style = OnvoTheme.type.caption.copy(fontSize = 11.sp),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val height = (placeable.height * (1f - collapse())).roundToInt()
                            layout(placeable.width, height) { placeable.place(0, 0) }
                        }.graphicsLayer { alpha = (1f - collapse() * 1.6f).coerceIn(0f, 1f) },
            )
        }
    }
}
