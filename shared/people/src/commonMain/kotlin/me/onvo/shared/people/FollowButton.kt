package me.onvo.shared.people

import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.SignInReason

enum class FollowStyle {
    /** Many below each other, so none of them shouts. */
    Row,

    /** The main button of a profile, as wide as its share of the line. */
    Profile,
}

/**
 * What a follow button does, for places that draw their own, such as a menu or the story viewer.
 * [FollowButton] uses it as well.
 */
@Stable
class FollowControl internal constructor(
    private val actions: PeopleActions,
    private val navigator: Navigator,
    private val haptics: Haptics,
) {
    internal var person: Author? = null
    internal var onFollow: () -> Unit = {}
    internal var onGone: () -> Unit = {}

    var relation: Relation by mutableStateOf(Relation.None)
        internal set

    /** Asks "Unfollow?" while it is true, because coming back to a private account needs an approval. */
    var isAsking: Boolean by mutableStateOf(false)
        private set

    /** Follows, takes a request back, unfollows or unblocks, whatever is next. A guest signs in first. */
    fun tap() {
        val person = person ?: return
        when (relation) {
            Relation.Self -> Unit
            Relation.Blocked -> {
                haptics.tap()
                actions.setBlocked(person, false)
            }
            Relation.None -> navigator.asMember(SignInReason.Follow) { change(person, true) }
            Relation.Requested -> change(person, false)
            Relation.Following -> if (person.isPrivate == true) isAsking = true else change(person, false)
        }
    }

    fun unfollow() {
        isAsking = false
        person?.let { change(it, false) }
    }

    fun stopAsking() {
        isAsking = false
    }

    private fun change(
        person: Author,
        follow: Boolean,
    ) {
        haptics.tap()
        actions.setFollowing(person, follow) { outcome ->
            when (outcome) {
                PeopleOutcome.Done -> if (follow) onFollow()
                PeopleOutcome.Gone -> onGone()
                PeopleOutcome.Unavailable, PeopleOutcome.Failed -> Unit
            }
        }
    }
}

/**
 * @param onFollow runs after a new follow or request, not after taking one back.
 * @param onGone the account does not exist any more.
 */
@Composable
fun rememberFollowControl(
    person: Author,
    onFollow: () -> Unit = {},
    onGone: () -> Unit = {},
): FollowControl {
    val actions = rememberPeopleActions()
    val navigator = LocalNavigator.current
    val haptics = rememberHaptics()
    val followed by rememberUpdatedState(onFollow)
    val gone by rememberUpdatedState(onGone)
    val control =
        remember(actions, navigator, haptics) {
            FollowControl(actions, navigator, haptics).also {
                it.onFollow = { followed() }
                it.onGone = { gone() }
            }
        }
    control.person = person
    control.relation = rememberRelation(person)
    return control
}

/**
 * The one button for how the viewer stands to a person: Follow, Requested, Following or Unblock.
 * The viewer sees "You" instead, and a guest signs in first.
 */
@Composable
fun FollowButton(
    person: Author,
    modifier: Modifier = Modifier,
    style: FollowStyle = FollowStyle.Row,
    onFollow: () -> Unit = {},
    onGone: () -> Unit = {},
) {
    if (person.isGuest) return
    val control = rememberFollowControl(person, onFollow, onGone)
    val isRow = style == FollowStyle.Row
    if (control.relation == Relation.Self) {
        Text(tr("people.you"), modifier, color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta)
        return
    }
    val isOn = control.relation == Relation.Following || control.relation == Relation.Requested
    val title =
        when (control.relation) {
            Relation.Blocked -> tr("profile.unblock")
            Relation.Requested -> tr("profile.follow.requested")
            Relation.Following -> tr("profile.follow.following")
            Relation.None, Relation.Self -> tr("profile.follow.follow")
        }
    val icon =
        when (control.relation) {
            Relation.None -> OnvoIcon.Plus
            Relation.Requested -> OnvoIcon.Clock.takeUnless { isRow }
            Relation.Following -> OnvoIcon.Check.takeUnless { isRow }
            Relation.Blocked, Relation.Self -> null
        }
    // Twenty of these on one screen need to say whom they are about.
    val spoken = if (isRow) "$title, ${person.name}" else title
    OnvoButton(
        title = title,
        onClick = control::tap,
        modifier =
            modifier
                .then(if (isRow) Modifier.animateContentSize(OnvoMotion.control()) else Modifier)
                .semantics {
                    contentDescription = spoken
                    selected = isOn
                },
        icon = icon,
        kind =
            when {
                control.relation != Relation.None -> ButtonKind.Secondary
                isRow -> ButtonKind.Inverse
                else -> ButtonKind.Primary
            },
        size = if (isRow) ButtonSize.Small else ButtonSize.Regular,
        fullWidth = !isRow,
    )
    if (control.isAsking) {
        UnfollowDialog(person, onConfirm = control::unfollow, onDismiss = control::stopAsking)
    }
}

/** For places that only know the account id. Draws nothing until the person is known. */
@Composable
fun FollowButton(
    userId: String,
    modifier: Modifier = Modifier,
    style: FollowStyle = FollowStyle.Row,
    onFollow: () -> Unit = {},
) {
    val people = peopleServices()?.people ?: return
    val profile by remember(people, userId) { people.observe(userId) }.collectAsStateWithLifecycle(people.peek(userId))
    profile?.let { FollowButton(it.author, modifier, style, onFollow) }
}
