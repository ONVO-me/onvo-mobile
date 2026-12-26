package me.onvo.feature.profile.page

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.media.OnvoGradient
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author

/**
 * The art behind the bar and the face. It moves slower than the page, so that the page slides over it.
 *
 * @param topInset the part under the status bar and the buttons.
 * @param scrolled how far the page has moved, read while drawing only.
 */
@Composable
internal fun ProfileBandArt(
    band: ProfileBand,
    person: Author?,
    height: Dp,
    topInset: Dp,
    scrolled: () -> Float,
    modifier: Modifier = Modifier,
    chip: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier.fillMaxWidth().height(height + topInset).clipToBounds()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = scrolled() * 0.4f }
                .clearAndSetSemantics {},
        ) {
            // It stays below the art, which fades in over it.
            if (person == null) {
                Box(Modifier.fillMaxSize().background(OnvoTheme.colors.fill))
            } else {
                CoverBackdrop(person.avatarUrlLarge ?: person.avatarUrl, person.name, Modifier.fillMaxSize(), blur = 36.dp)
            }
            Crossfade(band.address, animationSpec = OnvoMotion.fade()) { address ->
                if (address != null) RemoteImage(address, null, Modifier.fillMaxSize(), isCritical = true)
            }
        }
        Box(Modifier.fillMaxWidth().height(topInset + 28.dp).background(OnvoGradient.artUnderBar(OnvoTheme.colors.isDark)))
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.42f)
                .background(OnvoGradient.artTo(OnvoTheme.colors.canvas)),
        )
        chip()
    }
}

/** Names the pinned game whose art is shown, and opens it. */
@Composable
internal fun BoxScope.BandGame(
    game: Game,
    pageWidth: Dp,
    onOpen: () -> Unit,
) {
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            // Leaves the face alone, whatever the title.
            .widthIn(max = (pageWidth - 140.dp).coerceIn(120.dp, 320.dp))
            .padding(end = OnvoSpacing.page, bottom = OnvoSpacing.xs)
            .heightIn(min = OnvoSize.touch)
            .pressable(onClick = onOpen, shape = OnvoShape.pill),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            Modifier.glass(isInteractive = true).heightIn(min = 32.dp).padding(horizontal = OnvoSpacing.md, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Games, null, isSolid = true, size = 16.dp, tint = OnvoTheme.colors.text)
            Label(game.title, Modifier.weight(1f, fill = false), OnvoTheme.type.meta, OnvoTheme.colors.text)
            // Large text needs the room for the title.
            if (!isLargeText()) Icon(OnvoIcon.ArrowUpRight, null, size = 13.dp, tint = OnvoTheme.colors.textSecondary)
        }
    }
}
