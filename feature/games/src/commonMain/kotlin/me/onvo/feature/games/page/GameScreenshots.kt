package me.onvo.feature.games.page

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SectionHeader
import me.onvo.design.controls.pressable
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.MediaItem
import me.onvo.design.media.MediaViewerState
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.media.mediaViewerSource
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.Game

/** The pictures of a game as pages of the full screen viewer. The cover is the first of them. */
@Composable
internal fun gamePictures(game: Game): List<MediaItem> =
    game.images.mapIndexed { index, url -> MediaItem(url, label = PageWords.screenshot(index, game)) }

/** The pictures after the cover, which is large at the top of the page already. */
@Composable
internal fun GameScreenshots(
    game: Game,
    viewer: MediaViewerState,
    margin: Dp,
    modifier: Modifier = Modifier,
) {
    if (game.images.size < 2) return
    val pictures = gamePictures(game)
    val list = rememberLazyListState()
    Column(modifier, Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("games.page.screenshots"), Modifier.padding(horizontal = margin), count = pictures.size - 1)
        LazyRow(
            state = list,
            contentPadding = PaddingValues(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            flingBehavior = rememberSnapFlingBehavior(list),
        ) {
            itemsIndexed(pictures.drop(1), key = { _, picture -> picture.id }) { _, picture ->
                RemoteImage(
                    picture.url,
                    null,
                    Modifier
                        .size(ShotWidth, ShotWidth * 9 / 16)
                        .pressable(label = picture.label, onClick = { viewer.open(pictures, picture.id) })
                        .mediaViewerSource(viewer, picture.id, OnvoRadius.xl)
                        .artEdge(OnvoShape.xl)
                        .clip(OnvoShape.xl),
                    placeholder = ImagePlaceholder.Photo,
                )
            }
        }
    }
}

private val ShotWidth = 288.dp
