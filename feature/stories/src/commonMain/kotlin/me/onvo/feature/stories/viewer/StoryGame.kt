package me.onvo.feature.stories.viewer

import androidx.compose.runtime.Composable
import me.onvo.domain.games.GameRef
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.anyGame
import me.onvo.shared.cards.invite.GameShareCard
import me.onvo.shared.cards.invite.ManageInviteSheet
import me.onvo.shared.cards.invite.ShareCardSize

/** The game of a story with everything that can be done about it. Its sheets hold the story like any other, see `StageState`. */
@Composable
internal fun StoryGame(
    story: Story,
    ref: GameRef,
) = GameShareCard(
    ref = ref,
    // Only what the server attached can be answered. The address of a game in the words is just a game.
    source = InviteSource.Story(story.id).takeIf { story.game != null },
    size = ShareCardSize.Story,
    createdAt = story.createdAt,
    author = story.user,
)

@Composable
internal fun StoryInviteManager(
    story: Story,
    onDismiss: () -> Unit,
) {
    val ref = story.anyGame ?: return
    ManageInviteSheet(ref, ref.title.orEmpty(), InviteSource.Story(story.id), onDismiss)
}
