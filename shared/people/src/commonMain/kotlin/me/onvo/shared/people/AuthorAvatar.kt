package me.onvo.shared.people

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.design.badges.MemberName
import me.onvo.design.media.Avatar
import me.onvo.design.media.StoryRingState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryPerson
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

/** When a face shows that its person has a story. */
enum class AuthorRing {
    /** A ring for a running story. A tap opens an unseen one, else the profile. */
    Story,

    /** Never, for small faces and for lists about something else. */
    None,
}

/**
 * The face of a person. A tap opens the story when there is one the viewer has not seen, else the
 * profile. An anonymous person wears the mask and opens nothing.
 *
 * @param onClick replaces what a tap does.
 * @param opens false for a face inside a row that is a button itself.
 */
@Composable
fun AuthorAvatar(
    author: Author,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    ring: AuthorRing = AuthorRing.Story,
    isLive: Boolean = false,
    opens: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val story = if (ring == AuthorRing.Story && !author.isGuest) runningStory(author.id) else null
    val state =
        when {
            story == null -> StoryRingState.None
            story.isSeen -> StoryRingState.Seen
            else -> StoryRingState.Unseen
        }
    val navigator = if (opens && onClick == null && !author.isGuest) LocalNavigator.current else null
    val open: (() -> Unit)? =
        onClick ?: navigator?.let {
            {
                if (story != null && !story.isSeen) {
                    it.present(Sheet.Story(story.start.id, order = emptyList(), owner = author.id))
                } else {
                    it.open(Route.Profile(author.handle))
                }
            }
        }
    Avatar(
        url = author.avatarUrl,
        name = author.name,
        modifier = modifier,
        size = size,
        isGuest = author.isGuest,
        ring = state,
        isLive = isLive,
        fallbackUrl = author.avatarUrlLarge,
        label = if (state == StoryRingState.Unseen) tr("stories.row.a11y.person", "name" to author.name) else author.name,
        onClick = open,
    )
}

/** The name of a person with their seals. Anonymous people are "ONVO Guest" in the language of the app. */
@Composable
fun AuthorName(
    author: Author,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.headline,
    color: Color = OnvoTheme.colors.text,
    wraps: Boolean = false,
) {
    MemberName(
        name = if (author.isGuest) tr("guest.name") else author.name,
        modifier = modifier,
        isVerified = author.isVerified,
        membershipBadge = author.membershipBadge,
        creatorBadge = author.creatorBadge,
        badges = author.badges,
        style = style,
        color = color,
        wraps = wraps,
    )
}

/** What a route to this person carries. Accounts always have a username; a push may only know the id. */
val Author.handle: String get() = username.ifEmpty { id }

@Composable
private fun runningStory(userId: String): StoryPerson? {
    val people by (peopleServices()?.storyPeople ?: nobody).collectAsStateWithLifecycle()
    val story by remember(userId) { derivedStateOf { people[userId] } }
    return story
}

private val nobody: StateFlow<Map<String, StoryPerson>> = MutableStateFlow(emptyMap())
