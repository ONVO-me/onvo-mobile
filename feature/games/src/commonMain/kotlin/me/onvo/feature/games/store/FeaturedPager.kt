package me.onvo.feature.games.store

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.contextMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.OnvoGradient
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.games.state.StoreLayout
import me.onvo.navigation.coverSource
import me.onvo.shared.cards.game.GameCreatorLine
import me.onvo.shared.cards.game.GameScore
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.game.gameMenu
import me.onvo.shared.cards.game.gameTaps

/**
 * The newest games as posters that begin behind the header and melt into the page. It moves only by hand.
 *
 * @param height of a poster, the part behind the header included.
 */
@Composable
internal fun FeaturedPager(
    games: ImmutableList<Game>,
    layout: StoreLayout,
    height: Dp,
    onSettle: (Game) -> Unit,
    modifier: Modifier = Modifier,
    pager: PagerState = rememberPagerState { games.size },
) {
    LaunchedEffect(pager.settledPage, games) {
        delay(DWELL)
        games.getOrNull(pager.settledPage)?.let(onSettle)
    }
    // Defer off-screen featured poster precomposition until after initial Games Store mount
    // to avoid decoding two full-bleed covers simultaneously on frame 1.
    var warmBeyond by remember { mutableStateOf(false) }
    LaunchedEffect(games.size) {
        if (games.size > 1 && !warmBeyond) {
            delay(350)
            warmBeyond = true
        }
    }
    Column(modifier.fillMaxWidth()) {
        HorizontalPager(
            pager,
            Modifier.fillMaxWidth(),
            beyondViewportPageCount = if (warmBeyond) 1 else 0,
            key = { games[it].id },
        ) { page ->
            Poster(games[page], pager, page, games.size, layout, height)
        }
        if (games.size > 1) {
            Dots(games.size, pager.currentPage, Modifier.padding(start = layout.margin, top = OnvoSpacing.lg))
        }
    }
}

@Composable
private fun Poster(
    game: Game,
    pager: PagerState,
    page: Int,
    count: Int,
    layout: StoreLayout,
    height: Dp,
) {
    val taps = gameTaps()
    val place = "featured/${game.id}"
    val title = GameWords.title(game)
    val isStill = LocalReduceMotion.current
    Box(
        Modifier
            .fillMaxWidth()
            .contextMenu(gameMenu(game, taps), title),
        Alignment.BottomStart,
    ) {
        Box(
            Modifier
                .matchParentSize()
                .clearAndSetSemantics {}
                .clickable(interactionSource = null, indication = null) { taps.open(game, place) }
                .clipToBounds(),
        ) {
            RemoteImage(
                game.cover,
                null,
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .coverSource(place)
                    .graphicsLayer {
                        if (isStill) return@graphicsLayer
                        // The art lags behind the finger, so the posters seem to lie deeper than their words.
                        translationX = pager.getOffsetDistanceInPages(page) * size.width * DRIFT
                        scaleX = 1f + DRIFT
                        scaleY = 1f + DRIFT
                    },
                placeholder = ImagePlaceholder.Tone(title),
                isCritical = page == 0,
            )
            Box(Modifier.fillMaxWidth().height(TOP_SHADE).background(OnvoGradient.ArtTop))
        }
        Column(
            Modifier
                .fillMaxWidth()
                // Large words make the poster taller instead of being cut.
                .padding(top = height * 0.4f)
                .melt(FADE)
                .padding(top = FADE - 12.dp)
                .padding(horizontal = layout.margin),
            Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            Words(game, page, count) { taps.open(game, place) }
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                OnvoButton(tr(taps.playKey(game)), { taps.play(game) }, icon = OnvoIcon.Play, size = ButtonSize.Large)
                if (!isLargeText()) {
                    IconButton(
                        OnvoIcon.Bookmark,
                        tr(if (game.isSaved) "games.unsave" else "games.save"),
                        { taps.setSaved(game, !game.isSaved) },
                        surface = IconButtonSurface.Fill,
                        isOn = game.isSaved,
                        size = 52.dp,
                    )
                    IconButton(OnvoIcon.Share, tr("games.share"), { taps.share(game) }, surface = IconButtonSurface.Fill, size = 52.dp)
                }
            }
        }
    }
}

@Composable
private fun Words(
    game: Game,
    page: Int,
    count: Int,
    onOpen: () -> Unit,
) {
    val spoken = GameWords.spoken(game, prefix = tr("games.featured"))
    val position = tr("games.featured.position", "index" to page + 1, "count" to count)
    Column(
        Modifier
            .widthIn(max = 560.dp)
            .clickable(interactionSource = null, indication = null, onClickLabel = GameWords.title(game), onClick = onOpen)
            .clearAndSetSemantics {
                heading()
                text = AnnotatedString(spoken)
                stateDescription = position
                onClick(null) {
                    onOpen()
                    true
                }
            },
        Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Text(
            GameWords.title(game),
            style = OnvoTheme.type.display,
            maxLines = if (isLargeText()) 4 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (isLargeText()) GameCreatorLine(game, faceSize = 32.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            if (!isLargeText()) GameCreatorLine(game, Modifier.weight(1f, fill = false), faceSize = 24.dp)
            GameScore(game)
            Label(GameWords.players(game), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
    }
}

@Composable
private fun Dots(
    count: Int,
    current: Int,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    Row(modifier.clearAndSetSemantics {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        repeat(count) { index ->
            val width by animateDpAsState(if (index == current) 20.dp else 6.dp, OnvoTheme.motion.control(), label = "dot")
            Box(
                Modifier
                    .size(width, 6.dp)
                    .background(if (index == current) colors.text else colors.textTertiary.copy(alpha = 0.4f), OnvoShape.pill),
            )
        }
    }
}

/** The page comes up over the art. From [fade] on it is solid enough for text. */
@Composable
private fun Modifier.melt(fade: Dp): Modifier {
    val canvas = OnvoTheme.colors.canvas
    return drawWithCache {
        val edge = (fade.toPx() / size.height).coerceIn(0.01f, 0.9f)
        val brush =
            Brush.verticalGradient(
                0f to canvas.copy(alpha = 0f),
                edge * 0.35f to canvas.copy(alpha = 0.18f),
                edge * 0.7f to canvas.copy(alpha = 0.64f),
                edge to canvas.copy(alpha = 0.92f),
                (edge + 0.1f).coerceAtMost(1f) to canvas,
                1f to canvas,
            )
        onDrawBehind { drawRect(brush) }
    }
}

/** How high a poster is on this screen. */
internal fun posterHeight(
    width: Dp,
    window: Dp,
    isWide: Boolean,
): Dp = if (isWide) minOf(width * 0.56f, window * 0.72f) else minOf(width * 1.22f, window * 0.66f)

private val DWELL = 2.seconds
private val TOP_SHADE = 140.dp
private val FADE = 120.dp
private const val DRIFT = 0.12f
