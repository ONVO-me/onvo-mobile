package me.onvo.feature.profile.page

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoCountry
import me.onvo.design.badges.BadgeMark
import me.onvo.design.components.OfflineNote
import me.onvo.design.media.MediaItem
import me.onvo.design.media.MediaViewerState
import me.onvo.design.media.mediaViewerSource
import me.onvo.design.media.rememberMediaViewer
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.feature.profile.page.ProfileContract.Intent
import me.onvo.feature.profile.page.ProfileContract.Presence
import me.onvo.feature.profile.page.ProfileContract.State
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.shared.people.list.SuggestedPeopleSheet
import me.onvo.shared.posts.list.readable

/** Everything of a profile above its lists. */
@Composable
internal fun ProfileHeader(
    state: State,
    presence: Presence?,
    parts: ProfileParts,
    onIntent: (Intent) -> Unit,
    pageWidth: Dp,
    bandHeight: Dp,
    barBottom: Dp,
) {
    val person = state.shownPerson
    val profile = state.profile
    val hasArt = bandHeight > 0.dp
    val reduceMotion = LocalReduceMotion.current
    val viewer = rememberMediaViewer()
    val showPhoto = { person?.photo?.let { viewer.open(listOf(MediaItem(it, label = person.name))) } ?: Unit }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (hasArt) {
            ProfileBandArt(
                band = state.band,
                person = person,
                height = bandHeight,
                topInset = barBottom,
                scrolled = { if (reduceMotion) 0f else parts.scroll.scrolled.coerceAtMost(4_000f) },
            ) {
                val pinned = (state.band as? ProfileBand.OfGame)?.let { band -> state.games.shown.firstOrNull { it.id == band.id } }
                if (pinned != null) BandGame(pinned, pageWidth) { parts.doors.game(pinned) }
            }
        }
        Column(
            Modifier
                .readable()
                .then(if (hasArt) Modifier.pulledUp(35.dp) else Modifier.padding(top = barBottom + OnvoSpacing.sm))
                .padding(horizontal = OnvoSpacing.page),
        ) {
            Identity(state, person, hasArt, parts, showPhoto, Modifier.reportsEnd(parts.scroll), Modifier.photoSource(viewer, person))
            if (profile == null) {
                ProfileSkeleton(Modifier.padding(top = OnvoSpacing.lg))
            } else {
                Details(state, profile, presence, parts, onIntent, showPhoto)
            }
        }
        // Above the face it would cover the art.
        if (profile != null && state.isStale) {
            OfflineNote(
                tr("profile.offline.saved"),
                Modifier.readable().padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.md),
            )
        }
        AnimatedVisibility(state.showsSuggested && state.isOpen && state.suggested != null) {
            state.suggested?.let { SuggestedPeople(it, Modifier.padding(top = OnvoSpacing.xl)) }
        }
    }
}

@Composable
private fun Identity(
    state: State,
    person: Author?,
    hasArt: Boolean,
    parts: ProfileParts,
    onPhoto: () -> Unit,
    modifier: Modifier,
    faceModifier: Modifier,
) {
    if (person == null) return IdentityPlaceholder(modifier)
    var explains by remember { mutableStateOf(false) }
    val marks =
        remember(person) {
            BadgeMark.marks(person.membershipBadge, person.creatorBadge, person.badges, isVerified = person.isVerified)
        }
    Column(modifier) {
        ProfileFace(
            person = person,
            isSmall = state.profile?.smallAvatar == true,
            stories = state.stories,
            isOnArt = hasArt,
            onStory = { state.stories?.let { parts.doors.story(it, person) } },
            onPhoto = onPhoto,
            // The edge around the face sticks out of the text column.
            modifier = faceModifier.then(if (hasArt) Modifier.offset(x = (-6).dp) else Modifier),
        )
        ProfileName(
            person = person,
            marks = marks,
            country = state.profile?.country?.let { OnvoCountry.byCode[it.uppercase()] },
            onSeals = { explains = true },
            onCopyHandle = { parts.doors.copyHandle(person) },
            modifier = Modifier.padding(top = if (hasArt) OnvoSpacing.xs else 10.dp),
        )
    }
    if (explains) {
        BadgeSheet(marks, onDismiss = { explains = false })
    }
}

@Composable
private fun Details(
    state: State,
    profile: Profile,
    presence: Presence?,
    parts: ProfileParts,
    onIntent: (Intent) -> Unit,
    onPhoto: () -> Unit,
) {
    val doors = parts.doors
    val isBlocked = state.access == Profile.Access.Blocked
    val bio = profile.bio?.trim().orEmpty()
    if (bio.isNotEmpty()) ProfileBio(bio, doors.content, Modifier.padding(top = OnvoSpacing.md))
    ProfileLinks(
        url = doors.publicUrl(profile.username),
        links = profile.links,
        onLink = doors.address,
        onCopy = { doors.copyLink(profile.username, false) },
        onShare = { doors.share(profile) },
        onWeb = { doors.web(profile.username) },
        modifier = Modifier.padding(top = OnvoSpacing.sm),
    )
    if (!isBlocked) {
        ProfileCounts(
            profile = profile,
            isOpen = state.isOpen,
            plays = state.games.plays,
            hasMoreGames = state.gamesList.hasMore,
            onFollowers = { doors.followers(profile.username) },
            onFollowing = { doors.following(profile.username) },
        )
    }
    val below = Modifier.padding(top = OnvoSpacing.sm)
    if (state.isSelf) {
        OwnActions(below)
        if (state.target.isRoot) parts.shortcuts(Modifier.padding(top = OnvoSpacing.md))
        if (state.requests.isNotEmpty()) {
            RequestsRow(state.requests, state.hasMoreRequests, doors.requests, Modifier.padding(top = OnvoSpacing.md))
        }
    } else {
        Others(state, profile, isBlocked, doors, onIntent, onPhoto, below)
    }
    AnimatedVisibility(presence != null) {
        // It stays readable while it fades away.
        val last = remember { Last<Presence>() }.also { if (presence != null) it.value = presence }
        last.value?.let { room ->
            PresenceCard(room, profile.author, state.isSelf, { doors.room(room) }, Modifier.padding(top = OnvoSpacing.md))
        }
    }
    if (!state.isSelf && !isBlocked) parts.askBox(Modifier.padding(top = OnvoSpacing.md))
}

@Composable
private fun Others(
    state: State,
    profile: Profile,
    isBlocked: Boolean,
    doors: ProfileDoors,
    onIntent: (Intent) -> Unit,
    onPhoto: () -> Unit,
    modifier: Modifier,
) {
    var showsSuggested by remember { mutableStateOf(false) }
    val suggested = state.suggested?.takeIf { state.isOpen }
    OtherActions(
        person = profile.author,
        isBlocked = isBlocked,
        isMember = state.isMember,
        menu =
            ProfileMenu(
                onAsk = doors.ask,
                onShare = { doors.share(profile) },
                onCopyLink = { doors.copyLink(profile.username, true) },
                suggestedTitle = suggested?.titleKey,
                onSuggested = { showsSuggested = true },
                onPhoto = onPhoto.takeIf { state.stories != null && profile.author.photo != null },
            ),
        onFollowed = { onIntent(Intent.Followed) },
        onGone = { onIntent(Intent.Appeared) },
        modifier = modifier,
    )
    if (showsSuggested && suggested != null) SuggestedPeopleSheet(suggested) { showsSuggested = false }
}

private class Last<T : Any> {
    var value: T? = null
}

@Composable
private fun Modifier.photoSource(
    viewer: MediaViewerState,
    person: Author?,
): Modifier = person?.photo?.let { mediaViewerSource(viewer, it, radius = 43.dp) } ?: this

private fun Modifier.reportsEnd(scroll: ProfileScroll): Modifier = onGloballyPositioned { own ->
    val column = own.parentLayoutCoordinates ?: return@onGloballyPositioned
    // Both columns together give the place inside the header, wherever the list has scrolled to.
    scroll.identityEnd = column.positionInParent().y + own.positionInParent().y + own.size.height
}

/** Moves up over what is above it, and takes that much less room. */
private fun Modifier.pulledUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(placeable.width, (placeable.height - up).coerceAtLeast(0)) { placeable.place(0, -up) }
}
