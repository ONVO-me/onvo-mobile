package me.onvo.feature.stories.row

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.PrefetchImages
import me.onvo.design.media.StoryRingState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryPerson
import me.onvo.domain.stories.StoryPublishing
import me.onvo.feature.stories.logic.namedButton
import me.onvo.feature.stories.viewer.storyDoor
import me.onvo.shared.people.story.unseenStoryRing

/** What leads out of the row. */
internal class StoryRowExits(
    val onOpen: (StoryPerson) -> Unit = {},
    val onAdd: () -> Unit = {},
    val onRing: () -> Unit = {},
    val onProfile: (Author) -> Unit = {},
    val onShare: (Story) -> Unit = {},
    val onEdit: (Story) -> Unit = {},
    val onReport: (Story) -> Unit = {},
    val onBlock: (Author) -> Unit = {},
)

private val RING = 72.dp

/** The stories at the top of Home: the own ring first, then one for each person. */
@Composable
internal fun StoryRowScreen(
    state: StoryRowState,
    onIntent: (StoryRowIntent) -> Unit,
    exits: StoryRowExits,
    modifier: Modifier = Modifier,
) {
    if (!state.isVisible) return
    val list = rememberLazyListState()
    val title = tr("stories.row.title")
    // Watching goes on without a network.
    PrefetchImages(state.others.take(10).map { it.start.imageUrl }, DpSize(390.dp, 693.dp))
    LazyRow(
        modifier
            .fillMaxWidth()
            // TalkBack jumps from heading to heading.
            .semantics {
                contentDescription = title
                heading()
            },
        list,
        contentPadding = PaddingValues(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        if (state.me != null) {
            item("own", "ring") { OwnRing(state, state.me, onIntent, exits, Modifier.animateItem()) }
        }
        when {
            state.hasFailed -> if (state.me != null) item("failure") { Failure(state.isRetrying) { onIntent(StoryRowIntent.Retry) } }
            !state.isLoaded -> items(5, { "skeleton-$it" }, { "skeleton" }) { SkeletonRing() }
            state.isEmpty -> if (state.me != null && state.own == null && !state.isPublishing) item("first") { FirstStory(exits.onAdd) }
            else -> {
                people(state.others, false, onIntent, exits)
                people(state.muted, true, onIntent, exits)
            }
        }
    }
}

private fun LazyListScope.people(
    people: List<StoryPerson>,
    isMuted: Boolean,
    onIntent: (StoryRowIntent) -> Unit,
    exits: StoryRowExits,
) = items(people, { it.id }, { "ring" }) { person -> PersonRing(person, isMuted, onIntent, exits, Modifier.animateItem()) }

/** One place in the row: the ring and a short name under it. */
@Composable
private fun RingPlace(
    name: String?,
    modifier: Modifier = Modifier,
    face: @Composable () -> Unit,
) {
    val isLarge = isLargeText()
    Column(
        // Names of one word get a little more room than the ring. The rings keep their distance.
        modifier.width(if (isLarge) 120.dp else 76.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        face()
        if (name != null) {
            Text(
                name,
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.text,
                maxLines = if (isLarge) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PersonRing(
    person: StoryPerson,
    isMuted: Boolean,
    onIntent: (StoryRowIntent) -> Unit,
    exits: StoryRowExits,
    modifier: Modifier,
) {
    val label = tr("stories.row.a11y.person", "name" to person.user.name)
    val spoken = spokenRing(person, isOwn = false, isMuted)
    val menu =
        listOf(
            MenuEntry(tr("stories.row.menu.view"), OnvoIcon.Eye) { exits.onOpen(person) },
            MenuEntry(tr("stories.viewer.profile"), OnvoIcon.Person) { exits.onProfile(person.user) },
            MenuEntry(tr(if (isMuted) "stories.mute.undo" else "stories.mute"), if (isMuted) OnvoIcon.Bell else OnvoIcon.BellOff) {
                onIntent(StoryRowIntent.Mute(person, !isMuted))
            },
            MenuEntry(
                tr("stories.viewer.report"),
                OnvoIcon.Flag,
                isDestructive = true,
                startsSection = true,
            ) { exits.onReport(person.start) },
            MenuEntry(
                tr("postMenu.block", "username" to person.user.username),
                OnvoIcon.Ban,
                isDestructive = true,
            ) { exits.onBlock(person.user) },
        )
    RingPlace(
        person.user.name.substringBefore(' '),
        modifier
            .alpha(if (isMuted) 0.45f else 1f)
            .contextMenu(menu)
            .namedButton(label, tr("stories.row.a11y.openHint")) { exits.onOpen(person) }
            .semantics { stateDescription = spoken },
    ) {
        StoryRingFace(
            person.user,
            if (person.isSeen) StoryRingState.Seen else person.user.unseenStoryRing(),
            Modifier.storyDoor(person.id),
            person.game,
            RING,
        )
    }
}

/** The own place: the story, the way to add one, or how far a new one is. */
@Composable
private fun OwnRing(
    state: StoryRowState,
    me: Author,
    onIntent: (StoryRowIntent) -> Unit,
    exits: StoryRowExits,
    modifier: Modifier,
) {
    val own = state.own
    val newest = own?.stories?.lastOrNull()
    val menu =
        when {
            state.isPublishing -> emptyList()
            own == null || newest == null ->
                listOf(
                    MenuEntry(tr("stories.add"), OnvoIcon.Plus, onClick = exits.onAdd),
                    MenuEntry(tr("rings.title"), OnvoIcon.Palette, onClick = exits.onRing),
                )
            else ->
                listOf(
                    MenuEntry(tr("stories.row.menu.view"), OnvoIcon.Eye) { exits.onOpen(own) },
                    MenuEntry(tr("stories.add"), OnvoIcon.Plus, onClick = exits.onAdd),
                    MenuEntry(tr("rings.title"), OnvoIcon.Palette, onClick = exits.onRing),
                    MenuEntry(tr("stories.viewer.share"), OnvoIcon.Share) { exits.onShare(newest) },
                    MenuEntry(tr("stories.edit"), OnvoIcon.Pencil) { exits.onEdit(newest) },
                    MenuEntry(tr("stories.delete"), OnvoIcon.Trash, isDestructive = true) { onIntent(StoryRowIntent.AskToDelete(newest)) },
                )
        }
    val label = tr(if (own == null) "stories.add" else "stories.your")
    val action = tr(if (own == null) "stories.row.a11y.addHint" else "stories.row.a11y.openHint")
    val spoken =
        if (state.isPublishing) {
            publishing(
                state.publishing,
                isSpoken = true,
            )
        } else {
            own?.let { spokenRing(it, isOwn = true) }.orEmpty()
        }
    RingPlace(
        ownName(state),
        modifier
            .then(if (menu.isEmpty()) Modifier else Modifier.contextMenu(menu))
            .namedButton(label, action, enabled = !state.isPublishing) {
                if (own == null) {
                    exits.onAdd()
                } else {
                    exits.onOpen(own)
                }
            }.semantics {
                stateDescription = spoken
                if (state.isPublishing) disabled()
            },
    ) {
        val showAddBadge = own != null && !state.isPublishing
        val ownRingState =
            when {
                own == null -> StoryRingState.Own
                state.isPlus -> me.unseenStoryRing(overrideStyle = state.ownRingStyle)
                else -> StoryRingState.Unseen
            }
        Box(contentAlignment = Alignment.Center) {
            StoryRingFace(
                me,
                ownRingState,
                Modifier.storyDoor(me.id),
                if (showAddBadge) null else own?.game,
                RING,
                state.progress,
            )
            if (showAddBadge) {
                val addLabel = tr("stories.add")
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(26.dp)
                        .border(2.dp, OnvoTheme.colors.canvas, CircleShape)
                        .background(OnvoTheme.colors.action, CircleShape)
                        .pressable(label = addLabel, shape = CircleShape, onClick = exits.onAdd),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OnvoIcon.Plus, null, size = 15.dp, tint = OnvoTheme.colors.onAction)
                }
            }
        }
    }
}

/** Next to the words about a first story the ring needs no name of its own. */
@Composable
private fun ownName(state: StoryRowState): String? = when {
    state.isPublishing -> publishing(state.publishing, isSpoken = false)
    state.own == null && state.isLoaded && state.isEmpty -> null
    else -> tr("stories.your")
}

/** Several photos are counted. Under the ring there is only room for the numbers. */
@Composable
private fun publishing(
    phase: StoryPublishing,
    isSpoken: Boolean,
): String = if (phase is StoryPublishing.Uploading && phase.total > 1) {
    tr(if (isSpoken) "stories.composer.uploading" else "stories.row.uploaded", "done" to phase.done, "total" to phase.total)
} else {
    tr("stories.composer.sharing")
}

/** Adds one more story next to those that run already. */
@Composable
private fun AddRing(
    onAdd: () -> Unit,
    modifier: Modifier,
) = RingPlace(
    tr("stories.row.add"),
    modifier.namedButton(tr("stories.add"), tr("stories.row.a11y.addHint"), onClick = onAdd),
) {
    Box(Modifier.size(RING).background(OnvoTheme.colors.fill, CircleShape), Alignment.Center) {
        Icon(OnvoIcon.StoryAdd, null, size = 26.dp, tint = OnvoTheme.colors.text)
    }
}

@Composable
private fun SkeletonRing() = RingPlace(null, Modifier.skeleton()) {
    SkeletonCircle(size = RING)
    SkeletonLine(width = 48.dp, height = 10.dp)
}

/** The whole text is a button, because the own ring next to it does the same. */
@Composable
private fun FirstStory(onAdd: () -> Unit) = Column(
    Modifier
        .pressable(label = tr("stories.row.a11y.addHint"), onClick = onAdd)
        .widthIn(max = if (isLargeText()) 320.dp else 230.dp)
        .heightIn(min = RING),
    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
) {
    Text(tr("stories.row.firstTitle"), style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
    Text(tr("stories.row.firstBody"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
}

@Composable
private fun Failure(
    isRetrying: Boolean,
    onRetry: () -> Unit,
) = Column(
    Modifier.widthIn(max = 230.dp).heightIn(min = RING),
    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs, Alignment.CenterVertically),
) {
    Text(tr("stories.row.loadError"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    OnvoButton(
        tr("stories.viewer.retry"),
        onRetry,
        icon = OnvoIcon.Refresh,
        kind = ButtonKind.Secondary,
        size = ButtonSize.Small,
        isLoading = isRetrying,
    )
}
