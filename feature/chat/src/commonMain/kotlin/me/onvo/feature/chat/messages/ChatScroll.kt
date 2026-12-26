package me.onvo.feature.chat.messages

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import me.onvo.design.controls.TopBarState
import me.onvo.feature.chat.ChatLayout

/** Where somebody stands in a chat. */
@Stable
internal class ChatScroll(
    val list: LazyListState,
    private val density: Density,
) {
    /** Close enough to the newest message to count as reading it. */
    val isAtEnd by derivedStateOf {
        list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset <= with(density) { ChatLayout.end.toPx() }
    }

    /** The lowest row that is not hidden by the composer. */
    val lowestKey: Any? get() =
        list.layoutInfo.visibleItemsInfo
            .firstOrNull { it.offset + it.size > 0 }
            ?.key

    /** There is something above, so the bar needs its glass. */
    val bar = TopBarState { if (list.canScrollForward) Float.MAX_VALUE else 0f }

    /** From the first own movement on, nothing but the person decides where the list stands. */
    var wasTouched = false

    /** The newest row at the last look. */
    var newest: String? = null

    /** The unread line the list has gone to. */
    var openedAt: String? = null

    suspend fun toEnd() {
        // A long way is not a sight, so most of it is left out.
        if (list.firstVisibleItemIndex > FAR) list.scrollToItem(FAR)
        list.animateScrollToItem(0)
    }

    suspend fun center(index: Int) {
        val shown = list.layoutInfo.visibleItemsInfo
        val viewport = list.layoutInfo.viewportSize.height
        // Already whole on the screen: the light is enough.
        val here = shown.firstOrNull { it.index == index }
        if (here != null &&
            here.offset >= 0 &&
            here.offset + here.size <= list.layoutInfo.viewportEndOffset - list.layoutInfo.afterContentPadding
        ) {
            return
        }
        val distance = index - list.firstVisibleItemIndex
        if (distance > FAR) list.scrollToItem(index - FAR)
        if (distance < -FAR) list.scrollToItem(index + FAR)
        list.animateScrollToItem(index, -viewport / 3)
    }

    private companion object {
        const val FAR = 24
    }
}

@Composable
internal fun rememberChatScroll(): ChatScroll {
    val list = rememberLazyListState()
    val density = LocalDensity.current
    return remember(list, density) { ChatScroll(list, density) }
}
