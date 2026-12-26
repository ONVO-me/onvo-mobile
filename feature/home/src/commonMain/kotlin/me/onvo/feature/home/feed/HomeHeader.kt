package me.onvo.feature.home.feed

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.brand.OnvoWordmark
import me.onvo.design.components.Choice
import me.onvo.design.components.PillsSize
import me.onvo.design.components.SegmentedPills
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppLink.HomeFeed

private val BAR = 56.dp

/** Moves the bar away while somebody reads on, and back with the first pull the other way. */
@Stable
internal class HomeHeaderState(
    private val height: Float,
) : NestedScrollConnection {
    /** 0 while the bar is there, [height] below it when it is gone. */
    var offset by mutableFloatStateOf(0f)
        private set

    /** 1 while the bar is there. */
    val presence: Float get() = 1f + offset / height

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        // Only what the list really moved, so that the end of a list does not hide the bar.
        offset = (offset + consumed.y).coerceIn(-height, 0f)
        return Offset.Zero
    }

    fun show() {
        offset = 0f
    }
}

@Composable
internal fun rememberHomeHeaderState(): HomeHeaderState {
    val height = with(LocalDensity.current) { BAR.toPx() }
    return remember(height) { HomeHeaderState(height) }
}

/**
 * Search, the name and the bell, and below them the switch between the two feeds. The glass comes
 * once posts are under it. The switch stays while the bar above it moves away.
 *
 * @param isCovering posts are under the header.
 */
@Composable
internal fun HomeHeader(
    header: HomeHeaderState,
    isCovering: Boolean,
    /** Null for a guest, who has one feed. */
    feed: HomeFeed?,
    unread: Int,
    onFeed: (HomeFeed) -> Unit,
    onTop: () -> Unit,
    onSearch: () -> Unit,
    onNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    /** The width of the column beside the posts: name and switch stand above the posts. */
    side: Dp = 0.dp,
) {
    val glass by animateFloatAsState(if (isCovering) 1f else 0f, OnvoTheme.motion.fade(), label = "glass")
    Box(modifier.fillMaxWidth().graphicsLayer { translationY = header.offset }) {
        if (glass > 0f) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = glass }) {
                Box(Modifier.fillMaxSize().glass(shape = RectangleShape))
            }
        }
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(BAR)
                    .graphicsLayer { alpha = (header.presence * 1.6f - 0.6f).coerceIn(0f, 1f) }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(OnvoIcon.Search, tr("feed.search.label"), onSearch, size = 48.dp)
                Box(Modifier.weight(1f).offset(x = -side / 2), contentAlignment = Alignment.Center) {
                    val label = tr("feed.home.toTop")
                    Box(
                        Modifier.pressable(onClick = onTop).height(48.dp).padding(horizontal = OnvoSpacing.md).semantics {
                            contentDescription =
                                label
                        },
                        contentAlignment = Alignment.Center,
                    ) { OnvoWordmark(height = 26.dp, tint = OnvoTheme.colors.text, label = null) }
                }
                IconButton(OnvoIcon.Bell, tr("notif.title"), onNotifications, badge = unread, size = 48.dp)
            }
            if (feed != null) {
                Box(Modifier.fillMaxWidth().offset(x = -side / 2).padding(bottom = OnvoSpacing.sm), contentAlignment = Alignment.Center) {
                    SegmentedPills(
                        selection = feed,
                        choices =
                            persistentListOf(
                                Choice(HomeFeed.ForYou, tr("feed.home.forYou")),
                                Choice(HomeFeed.Following, tr("feed.home.following")),
                            ),
                        onSelect = onFeed,
                        size = PillsSize.Compact,
                        label = tr("feed.home.switch"),
                    )
                }
            }
        }
    }
}
