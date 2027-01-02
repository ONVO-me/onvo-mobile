package me.onvo.feature.stories.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.components.CappedText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.anyGame
import me.onvo.domain.stories.words
import me.onvo.feature.stories.logic.StoryText

/** What the card asks the rest of the viewer for. */
internal class StoryCardActions(
    val onReady: (String) -> Unit,
    val onReload: () -> Unit,
    val onProfile: () -> Unit,
    val onPerson: (String) -> Unit,
    val onLink: (String) -> Unit,
    val onPause: (Boolean) -> Unit,
    val onMenu: () -> Unit,
    /** For TalkBack, which has no swipes for them. */
    val spoken: @Composable (Story) -> List<CustomAccessibilityAction>,
)

/** One story: the picture, who shared it, the words, and the game with its live state. */
@Composable
internal fun StoryCard(
    story: Story,
    art: String?,
    playback: StoryPlayback,
    isOwn: Boolean,
    isOver: Boolean,
    clock: () -> Long,
    /** How visible everything but the picture is. */
    controls: () -> Float,
    actions: StoryCardActions,
    modifier: Modifier = Modifier,
    game: @Composable (Story, GameRef) -> Unit,
) {
    val words = remember(story.caption, story.game) { StoryText.of(story.words.text) }
    val ref = remember(story.caption, story.game) { story.anyGame }
    var hasNoArt by remember(story.id) { mutableStateOf(false) }
    var hasArt by remember(story.id) { mutableStateOf(false) }
    var attempt by remember(story.id) { mutableIntStateOf(0) }
    val isCurrent = story.id == playback.current
    var videoReady by remember(story.id) { mutableStateOf(false) }
    // The neighbour that slides in may have its picture long before its time begins.
    // Video stories hold the progress timer until the video is ready to play (or fails).
    LaunchedEffect(isCurrent, hasArt, hasNoArt, videoReady, story.video) {
        if (!isCurrent) return@LaunchedEffect
        val ready = if (story.video != null) videoReady || hasNoArt else hasArt || hasNoArt
        if (ready) actions.onReady(story.id)
    }
    val shape = OnvoShape.card
    Box(modifier.clip(shape).background(Color.Black)) {
        key(story.id) {
            StoryArtwork(
                address = story.imageUrl ?: art,
                isArt = story.game != null,
                attempt = attempt,
                // It may load by itself after a while.
                onReady = {
                    hasNoArt = false
                    hasArt = true
                },
                onFailure = { hasNoArt = true },
                modifier = Modifier.fillMaxSize(),
            )
            story.video?.takeIf { !isOver }?.let { video ->
                StoryFilm(
                    video = video,
                    playback = playback,
                    storyId = story.id,
                    clock = clock,
                    onReady = { videoReady = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(Modifier.fillMaxSize().background(StoryShadeTop).background(StoryShadeBottom))
        Box(Modifier.fillMaxSize().storySpeech(story, ref, words, playback, actions))
        Column(
            Modifier.fillMaxSize().graphicsLayer { alpha = controls() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StoryHeader(story, playback, isOwn, clock, actions.onProfile, actions.onPause, actions.onMenu)
            Spacer(Modifier.weight(1f))
            if (hasNoArt && !isOver) {
                PictureFailure {
                    hasNoArt = false
                    attempt++
                    actions.onReload()
                }
                Spacer(Modifier.weight(1f))
            }
            if (!isOver) {
                Column(
                    Modifier.padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.md, bottom = OnvoSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
                ) {
                    if (!words.isEmpty) {
                        // The button of the game must stay on the screen, whatever the words need.
                        StoryWords(
                            words,
                            isAlone = ref == null && story.imageUrl == null,
                            onPerson = actions.onPerson,
                            onLink = actions.onLink,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (ref != null) CappedText(1.5f) { game(story, ref) }
                }
            }
        }
        Ended(isOver, controls)
        Box(Modifier.fillMaxSize().border(0.5.dp, Color.White.copy(alpha = 0.08f), shape))
    }
}

@Composable
private fun BoxScope.Ended(
    isOver: Boolean,
    controls: () -> Float,
) {
    AnimatedVisibility(
        isOver,
        Modifier.align(Alignment.Center).graphicsLayer { alpha = controls() },
        enter = OnvoTheme.motion.appear,
        exit = OnvoTheme.motion.disappear,
    ) {
        Column(
            Modifier
                .padding(OnvoSpacing.xl)
                .background(Color.Black.copy(alpha = 0.5f), OnvoShape.card)
                .padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.lg)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            Icon(OnvoIcon.Clock, null, size = 28.dp, tint = Color.White)
            Text(tr("stories.viewer.ended"), style = OnvoTheme.type.headline, color = Color.White, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PictureFailure(onRetry: () -> Unit) {
    Column(
        Modifier.padding(horizontal = OnvoSpacing.page),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Text(
            tr("stories.viewer.imageError"),
            style = OnvoTheme.type.callout,
            color = Color.White.copy(alpha = 0.76f),
            textAlign = TextAlign.Center,
        )
        OnvoButton(tr("stories.viewer.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Glass, size = ButtonSize.Small)
    }
}

/** The picture for TalkBack: what it is, and every way to move on from it. */
@Composable
private fun Modifier.storySpeech(
    story: Story,
    game: GameRef?,
    words: StoryText,
    playback: StoryPlayback,
    actions: StoryCardActions,
): Modifier {
    val name = story.user.name
    val label =
        if (game == null) {
            tr("stories.viewer.a11y.photo", "name" to name)
        } else {
            tr("stories.viewer.a11y.game", "game" to game.title.orEmpty(), "name" to name)
        }
    val series = playback.seriesOf(story.id)
    val place = if (series.size > 1) tr("stories.viewer.position", "n" to series.indexOf(story.id) + 1, "total" to series.size) else null
    val spoken = actions.spoken(story)
    return semantics {
        contentDescription = listOf(label, words.text).filter { it.isNotEmpty() }.joinToString("\n")
        if (place != null) stateDescription = place
        role = Role.Image
        customActions = spoken
    }
}
