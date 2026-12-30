package me.onvo.feature.chat.messages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.onvo.design.controls.LiftState
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatThreadState
import me.onvo.feature.chat.ChatIntro
import me.onvo.feature.chat.ChatLayout
import me.onvo.feature.chat.imeFollowsScroll

/**
 * The messages, the newest at the bottom.
 *
 * The list is built upside down, so its beginning is the newest message: the keyboard, older pages
 * and pictures above never move what somebody reads.
 */
@Composable
internal fun MessageList(
    thread: ChatThreadState,
    rows: ImmutableList<ChatRow>,
    scene: ChatScene,
    unread: String?,
    scroll: ChatScroll,
    lift: LiftState,
    handler: MessageHandler,
    canPlay: (ChatRow.Message) -> Boolean,
    onLoadOlder: () -> Unit,
    onAppeared: (ChatLine) -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val list = scroll.list
    val arrivals = remember { Arrivals() }
    arrivals.look(rows)
    KeepPlace(rows, unread, scroll)
    GoToSpot(rows, thread.spot, scroll)
    ReportAppeared(rows, scroll, onAppeared)
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().imeFollowsScroll(),
            state = list,
            contentPadding =
                PaddingValues(
                    start = OnvoSpacing.md,
                    end = OnvoSpacing.md,
                    top = padding.calculateTopPadding() + OnvoSpacing.sm,
                    bottom = padding.calculateBottomPadding() + OnvoSpacing.sm,
                ),
            reverseLayout = true,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(rows, key = { it.key }, contentType = { it::class }) { row ->
                val item = Modifier.widthIn(max = ChatLayout.column).fillMaxWidth()
                when (row) {
                    is ChatRow.Message ->
                        MessageRow(
                            row,
                            scene,
                            canPlay(row),
                            handler,
                            lift,
                            arriving(arrivals.isFresh(row.key), row.line.isMine)
                                .then(item)
                                .spotlight(thread.spot?.takeIf { it.line == row.line.id }?.number)
                                .padding(top = if (row.line.startsRun) ChatLayout.gap else ChatLayout.run),
                        )
                    is ChatRow.Day -> DayRow(row.heading, Modifier.animateItem().then(item))
                    ChatRow.Unread -> UnreadRow(Modifier.animateItem().then(item))
                    ChatRow.Gap -> GapRow(item)
                    is ChatRow.Older -> OlderRow(row.hasFailed, thread.lines.firstOrNull()?.id, onLoadOlder, item)
                    ChatRow.Intro -> ChatIntro(thread, item)
                }
            }
        }
        FloatingDay(rows, scroll, Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding() + OnvoSpacing.sm))
    }
}

/** Knows which rows came while the chat was open, so that only those make an entrance. */
private class Arrivals {
    private var newest: String? = null
    private val fresh = HashSet<String>()

    fun look(rows: List<ChatRow>) {
        val now = (rows.firstOrNull() as? ChatRow.Message)?.key ?: return
        if (now == newest) return
        val before = newest
        newest = now
        if (before == null || rows.none { it.key == before }) return
        for (row in rows) {
            if (row.key == before) break
            if (row is ChatRow.Message) fresh += row.key
        }
    }

    fun isFresh(key: String) = key in fresh
}

/** An own message rises out of the field it was written in. Others fade in where they belong. */
@Composable
private fun LazyItemScope.arriving(
    isFresh: Boolean,
    isMine: Boolean,
): Modifier {
    val reduceMotion = LocalReduceMotion.current
    val isMirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val item =
        Modifier.animateItem(
            fadeInSpec = if (isMine && !reduceMotion) null else OnvoMotion.fade(),
            placementSpec = if (reduceMotion) null else OnvoMotion.layout(),
            fadeOutSpec = OnvoMotion.fade(),
        )
    if (!isFresh || !isMine || reduceMotion) return item
    // Scrolling away and back must not play it again, and neither must the answer of the server.
    var hasArrived by rememberSaveable { mutableStateOf(false) }
    val way = remember { Animatable(if (hasArrived) 1f else 0f) }
    LaunchedEffect(Unit) {
        way.animateTo(1f, OnvoMotion.layout())
        hasArrived = true
    }
    return item.graphicsLayer {
        val left = 1f - way.value
        translationY = left * 64.dp.toPx()
        scaleX = 1f - 0.08f * left
        scaleY = 1f - 0.08f * left
        alpha = (way.value * 2.5f).coerceIn(0f, 1f)
        transformOrigin = TransformOrigin(if (isMirrored) 0f else 1f, 1f)
    }
}

/** Lights a row up for a moment, for a message that somebody was led to. */
@Composable
private fun Modifier.spotlight(number: Int?): Modifier {
    if (number == null) return this
    var isLit by remember(number) { mutableStateOf(true) }
    LaunchedEffect(number) {
        delay(1_600)
        isLit = false
    }
    val light = animateFloatAsState(if (isLit) 1f else 0f, tween(if (isLit) 150 else 500), label = "spot")
    val color = OnvoTheme.colors.accentSoft
    return drawBehind {
        val alpha = light.value
        if (alpha == 0f) return@drawBehind
        val side = 8.dp.toPx()
        drawRoundRect(
            color,
            topLeft = Offset(-side, 0f),
            size = Size(size.width + 2 * side, size.height + 6.dp.toPx()),
            cornerRadius = CornerRadius(OnvoRadius.xl.toPx()),
            alpha = alpha,
        )
    }
}

/** Follows new messages at the end, and begins at the first unread one. */
@Composable
private fun KeepPlace(
    rows: ImmutableList<ChatRow>,
    unread: String?,
    scroll: ChatScroll,
) {
    val list = scroll.list
    val height = LocalWindowInfo.current.containerSize.height
    val isDragged by list.interactionSource.collectIsDraggedAsState()
    SideEffect {
        if (isDragged) scroll.wasTouched = true
        val newest = rows.firstOrNull { it is ChatRow.Message } as? ChatRow.Message ?: return@SideEffect
        val before = scroll.newest
        scroll.newest = newest.key
        if (unread != null && unread != scroll.openedAt && !scroll.wasTouched) {
            scroll.openedAt = unread
            val index = rows.indexOf(ChatRow.Unread)
            // Far down is as far as it goes when only a few are new, so the end stays the end.
            if (index >= 0) list.requestScrollToItem(index, -(height * 0.62f).toInt())
            return@SideEffect
        }
        // The list holds on to the row it stands at, so a new one below would stay out of sight.
        if (before != null && before != newest.key && (scroll.isAtEnd || newest.line.delivery == ChatLine.Delivery.Sending)) {
            list.requestScrollToItem(0)
        }
    }
}

@Composable
private fun GoToSpot(
    rows: ImmutableList<ChatRow>,
    spot: ChatThreadState.Spot?,
    scroll: ChatScroll,
) {
    val now by rememberUpdatedState(rows)
    LaunchedEffect(spot?.number) {
        if (spot == null) return@LaunchedEffect
        scroll.wasTouched = true
        val index = snapshotFlow { now.indexOfFirst { it.key == spot.line } }.first { it >= 0 }
        scroll.center(index)
    }
}

/** Tells about messages that are on the screen by themselves. */
@Composable
private fun ReportAppeared(
    rows: ImmutableList<ChatRow>,
    scroll: ChatScroll,
    onAppeared: (ChatLine) -> Unit,
) {
    val now by rememberUpdatedState(rows)
    val appeared by rememberUpdatedState(onAppeared)
    LaunchedEffect(scroll) {
        val told = HashSet<String>()
        snapshotFlow {
            scroll.list.layoutInfo.visibleItemsInfo
                .map { it.key }
        }.distinctUntilChanged().collect { keys ->
            for (row in now) {
                if (row is ChatRow.Message && row.key in keys && told.add(row.key)) appeared(row.line)
            }
        }
    }
}

/** The day of what is on screen, while the list moves. */
@Composable
private fun FloatingDay(
    rows: ImmutableList<ChatRow>,
    scroll: ChatScroll,
    modifier: Modifier,
) {
    val now by rememberUpdatedState(rows)
    var isShown by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf<ChatLine.Heading?>(null) }
    LaunchedEffect(scroll) {
        launch {
            snapshotFlow { scroll.list.isScrollInProgress && !scroll.isAtEnd }.collectLatest { moves ->
                if (!moves) delay(900)
                isShown = moves
            }
        }
        snapshotFlow {
            scroll.list.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.collect { index ->
            // Without a message above there is a heading right here.
            day = index?.let { now.getOrNull(it) as? ChatRow.Message }?.day
        }
    }
    AnimatedVisibility(isShown && day != null, modifier, enter = fadeIn(OnvoMotion.fade()), exit = fadeOut(OnvoMotion.fade())) {
        val heading = day ?: return@AnimatedVisibility
        Text(
            heading.text(),
            Modifier
                .clearAndSetSemantics {}
                .background(OnvoTheme.colors.cardRaised, OnvoShape.pill)
                .padding(horizontal = OnvoSpacing.md, vertical = 6.dp),
            style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.textSecondary,
        )
    }
}
