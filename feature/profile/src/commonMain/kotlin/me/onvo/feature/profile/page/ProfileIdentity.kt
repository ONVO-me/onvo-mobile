package me.onvo.feature.profile.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import me.onvo.core.format.ContentLink
import me.onvo.core.format.ContentLinks
import me.onvo.core.format.OnvoCountry
import me.onvo.design.badges.BadgeMark
import me.onvo.design.badges.MemberName
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.StoryRingState
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.shared.people.leftToRight
import me.onvo.shared.people.story.unseenStoryRing

/** The face, with a ring while there is a story. Then a tap plays it, and holding the face shows the photo. */
@Composable
internal fun ProfileFace(
    person: Author,
    stories: ProfileStories?,
    isOnArt: Boolean,
    onStory: () -> Unit,
    onPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val photo = person.photo
    val open = if (stories != null) onStory else onPhoto.takeIf { photo != null }
    val seesPhoto = MenuEntry(tr("profile.viewAvatar"), OnvoIcon.PersonCircle, onClick = onPhoto)
    val haloShape = if (person.isBusiness) RoundedCornerShape(percent = 28) else CircleShape
    Avatar(
        url = person.avatarUrlLarge ?: person.avatarUrl,
        name = person.name,
        // The edge keeps the face apart from the art behind it.
        modifier =
            modifier
                .contextMenu(if (stories != null && photo != null) listOf(seesPhoto) else emptyList())
                .then(if (isOnArt) Modifier.background(OnvoTheme.colors.canvas, haloShape).padding(6.dp) else Modifier),
        size = 108.dp,
        isBusiness = person.isBusiness,
        ring =
            when (stories?.areSeen) {
                null -> StoryRingState.None
                true -> StoryRingState.Seen
                false -> person.unseenStoryRing()
            },
        fallbackUrl = person.avatarUrl,
        label = if (stories != null) tr("profile.story", "username" to person.username) else tr("profile.viewAvatar"),
        onClick = open,
    )
}

/** Accounts without a photo get a drawing of the site, which is nothing to look at. */
internal val Author.photo: String? get() = (avatarUrlLarge ?: avatarUrl)?.takeIf { it.startsWith("http") }

/** Name with seals, handle and flag. */
@Composable
internal fun ProfileName(
    person: Author,
    marks: List<BadgeMark>,
    country: OnvoCountry?,
    onSeals: () -> Unit,
    onCopyHandle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = tr("games.replies.copy")
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MemberName(
            name = person.name,
            marks = marks,
            modifier =
                Modifier
                    // The seals stand inside the text, so the whole name is the target.
                    .then(if (marks.isEmpty()) Modifier else Modifier.pressable(onClick = onSeals, shape = OnvoShape.sm))
                    .semantics { heading() },
            style = OnvoTheme.type.title,
            wraps = true,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "@${person.username}".leftToRight(),
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .contextMenu(listOf(MenuEntry(copy, OnvoIcon.Copy, onClick = onCopyHandle)))
                        .padding(vertical = 3.dp),
                color = OnvoTheme.colors.textSecondary,
                style = OnvoTheme.type.meta,
            )
            if (country != null) {
                val from = tr("profile.country", "country" to country.name(LocalLanguage.current))
                Text(country.flag, Modifier.clearAndSetSemantics { contentDescription = from }, style = OnvoTheme.type.callout)
            }
        }
    }
}

/** What somebody says about themselves. Addresses, @names and #topics in it can be tapped. */
@Composable
internal fun ProfileBio(
    text: String,
    onLink: (ContentLink) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = OnvoTheme.colors.accent
    val words = remember(text, accent) { bio(text, SpanStyle(accent, fontWeight = FontWeight.SemiBold), onLink) }
    SelectionContainer(modifier) {
        Text(
            text = words,
            modifier = Modifier.fillMaxWidth(),
            color = OnvoTheme.colors.text,
            style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
            textAlign = TextAlign.Center,
            maxLines = 4,
        )
    }
}

private fun bio(
    text: String,
    style: SpanStyle,
    onLink: (ContentLink) -> Unit,
): AnnotatedString = buildAnnotatedString {
    var from = 0
    for (link in ContentLinks.find(text).filterNot { it is ContentLink.Hashtag }.sortedBy(ContentLink::start)) {
        if (link.start < from) continue
        append(text.substring(from, link.start))
        withLink(LinkAnnotation.Clickable("bio/${link.start}", TextLinkStyles(style)) { onLink(link) }) {
            append(text.substring(link.start, link.end))
        }
        from = link.end
    }
    append(text.substring(from))
}

/** The room of the face, name and handle while nothing is known. */
@Composable
internal fun IdentityPlaceholder(modifier: Modifier = Modifier) {
    Column(modifier.skeleton(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.background(OnvoTheme.colors.canvas, CircleShape).padding(6.dp)) { SkeletonCircle(size = 86.dp) }
        SkeletonLine(width = 170.dp, height = 20.dp)
        SkeletonLine(width = 96.dp)
    }
}
