package me.onvo.feature.profile.page

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** Where the page stands, and what that means for the bar above it. */
@Stable
class ProfileScroll(
    val list: LazyListState,
) {
    private var barBottom by mutableFloatStateOf(0f)
    private var artEnd by mutableFloatStateOf(0f)

    /** Where the name ends, measured from the top of the header. */
    var identityEnd by mutableFloatStateOf(Float.MAX_VALUE)
        internal set

    private val places = mutableMapOf<ProfileTab, Place>()

    /** How far the header has moved up. Endless once it is gone. */
    val scrolled: Float
        get() = if (list.firstVisibleItemIndex > HEADER) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat()

    /** The end of the art has arrived below the bar. */
    val isCovering: Boolean get() = scrolled > artEnd

    /** The person is no longer on screen, so the bar says the name. */
    val isCollapsed: Boolean get() = scrolled > identityEnd - barBottom

    val areTabsPinned: Boolean
        get() =
            when {
                list.firstVisibleItemIndex > TABS -> true
                else ->
                    list.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == TABS }
                        ?.let { it.offset < barBottom } ?: false
            }

    internal fun measure(
        barBottom: Float,
        artEnd: Float,
    ) {
        this.barBottom = barBottom
        this.artEnd = artEnd
    }

    /**
     * Every tab goes back to where it was left, while the tabs stay below the bar. With the header on
     * screen nothing has to move, and older places mean nothing any more.
     */
    fun leave(
        from: ProfileTab,
        to: ProfileTab,
    ) {
        if (!areTabsPinned) return places.clear()
        places[from] = Place(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        places[to]?.let { list.requestScrollToItem(it.index, it.offset) } ?: toTabs()
    }

    /** The first row of the list, with the tabs just below the bar. */
    fun toTabs() {
        if (areTabsPinned) list.requestScrollToItem(TABS, -barBottom.roundToInt() + 1)
    }

    private class Place(
        val index: Int,
        val offset: Int,
    )

    private companion object {
        const val HEADER = 0
        const val TABS = 1
    }
}

@Composable
fun rememberProfileScroll(list: LazyListState = rememberLazyListState()): ProfileScroll = remember(list) { ProfileScroll(list) }
