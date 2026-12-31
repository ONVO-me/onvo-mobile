package me.onvo.feature.games.store

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.media.artScrim
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.feature.games.state.StoreLayout
import me.onvo.shared.cards.game.GameCover
import me.onvo.shared.cards.game.GameGridCard
import me.onvo.shared.cards.game.GameRow
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.game.gameTaps

/** A heading and a row that runs to both edges. */
@Composable
internal fun Rail(
    title: String,
    margin: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = StoreLayout.Gutter,
    onSeeAll: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
    SectionHeader(
        title,
        Modifier.padding(horizontal = margin),
        actionTitle = if (onSeeAll != null) tr("games.seeAll") else null,
        onAction = onSeeAll ?: {},
    )
    val list = rememberLazyListState()
    LazyRow(
        state = list,
        contentPadding = PaddingValues(horizontal = margin),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        flingBehavior = rememberSnapFlingBehavior(list),
        content = content,
    )
}

/** Games this member played, ready to go on. One tap on the button is enough. */
@Composable
internal fun ContinueRail(
    games: ImmutableList<Game>,
    layout: StoreLayout,
    onSeeAll: () -> Unit,
) = Rail(tr("games.continue.title"), layout.margin, onSeeAll = onSeeAll) {
    items(games, key = { it.id }, contentType = { "continue" }) { ContinueCard(it, Modifier.width(layout.railCard).animateItem()) }
}

@Composable
private fun ContinueCard(
    game: Game,
    modifier: Modifier,
) {
    val taps = gameTaps()
    val place = "continue/${game.id}"
    val title = GameWords.title(game)
    Column(modifier, Arrangement.spacedBy(10.dp)) {
        Box {
            GameCover(game, Modifier.fillMaxWidth().pressable({ taps.open(game, place) }, label = title), place = place)
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(OnvoSpacing.sm)
                    .size(40.dp)
                    .background(OnvoTheme.colors.action, CircleShape)
                    .pressable({ taps.play(game) }, label = tr("games.continue.open", "title" to title), shape = CircleShape),
                Alignment.Center,
            ) {
                Icon(
                    OnvoIcon.Play,
                    tr("games.continue.open", "title" to title),
                    isSolid = true,
                    size = 19.dp,
                    tint = OnvoTheme.colors.onAction,
                )
            }
        }
        Text(title, style = OnvoTheme.type.headline, maxLines = if (isLargeText()) 2 else 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun PopularRail(
    games: ImmutableList<Game>,
    layout: StoreLayout,
    onSeeAll: () -> Unit,
) = Rail(tr("games.sort.popular"), layout.margin, onSeeAll = onSeeAll) {
    items(games, key = { it.id }, contentType = { "popular" }) { GameGridCard(it, "popular", Modifier.width(layout.railCard).animateItem()) }
}

/** The best rated games in pages of three, each with its place. */
@Composable
internal fun TopRatedRail(
    games: ImmutableList<Game>,
    layout: StoreLayout,
    onSeeAll: () -> Unit,
) {
    val pages = remember(games) { games.chunked(PAGE) }
    Rail(tr("games.topRated"), layout.margin, spacing = OnvoSpacing.xl, onSeeAll = onSeeAll) {
        itemsIndexed(pages, key = { _, page -> page.first().id }, contentType = { _, _ -> "rated-page" }) { index, page ->
            Column(Modifier.width(layout.rankedPage)) {
                page.forEachIndexed { row, game -> GameRow(game, "rated", rank = index * PAGE + row + 1) }
            }
        }
    }
}

/** Every genre that has games, with the art of its best one, in two lines. */
@Composable
internal fun GenreRail(
    tiles: ImmutableList<GenreTile>,
    layout: StoreLayout,
    onOpen: (GameCategory) -> Unit,
) {
    val lines = if (tiles.size > ONE_LINE) 2 else 1
    val columns = remember(tiles, lines) { tiles.chunked(lines) }
    Rail(tr("games.store.genres"), layout.margin) {
        items(columns, key = { it.first().genre.name }, contentType = { "genre-col" }) { column ->
            Column(verticalArrangement = Arrangement.spacedBy(StoreLayout.Gutter)) {
                for (tile in column) GenreCard(tile, Modifier.width(if (layout.isWide) 208.dp else 164.dp)) { onOpen(tile.genre) }
            }
        }
    }
}

@Composable
internal fun GenreCard(
    tile: GenreTile,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) = CoverImage(
    tile.game.cover,
    GameWords.title(tile.game),
    modifier.pressable(onOpen, shape = OnvoShape.xl),
    aspect = GENRE_ASPECT,
    radius = OnvoRadius.xl,
) {
    Box(Modifier.matchParentSize().artScrim())
    Text(
        tr(tile.genre.titleKey),
        Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = OnvoSpacing.md),
        style = OnvoTheme.type.headline,
        color = Color.White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The poster, ranked list and genre shelves before anything is known. */
@Composable
internal fun StoreSkeleton(
    layout: StoreLayout,
    height: Dp,
) = Column(Modifier.fillMaxWidth().skeleton(), Arrangement.spacedBy(OnvoSpacing.section)) {
    Box(Modifier.fillMaxWidth().height(height)) {
        SkeletonBox(Modifier.matchParentSize(), 0.dp)
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(OnvoTheme.colors.canvas)
                .padding(layout.margin),
            Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            SkeletonLine(width = 220.dp, height = 30.dp)
            SkeletonLine(width = 160.dp)
            SkeletonBox(Modifier.size(148.dp, 52.dp), 26.dp)
        }
    }
    Column(Modifier.padding(horizontal = layout.margin), Arrangement.spacedBy(OnvoSpacing.md)) {
        SkeletonLine(width = 140.dp, height = 18.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(StoreLayout.Gutter)) {
            repeat(2) {
                Column(Modifier.width(layout.railCard), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBox(Modifier.fillMaxWidth().height(layout.railCard * 0.56f), OnvoRadius.lg)
                    SkeletonLine(width = 130.dp, height = 14.dp)
                }
            }
        }
    }
    Column(Modifier.padding(horizontal = layout.margin), Arrangement.spacedBy(OnvoSpacing.md)) {
        SkeletonLine(width = 120.dp, height = 18.dp)
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                SkeletonBox(Modifier.size(72.dp, 54.dp), OnvoRadius.md)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonLine(width = 150.dp, height = 14.dp)
                    SkeletonLine(width = 96.dp, height = 12.dp)
                }
            }
        }
    }
}

private const val PAGE = 3
private const val ONE_LINE = 4
private const val GENRE_ASPECT = 1.75f
