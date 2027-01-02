package me.onvo.shared.people

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.ToastCenter
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.Relationships
import me.onvo.navigation.ShareItem
import me.onvo.navigation.SharePerson

/** How a change between the viewer and somebody else ended. */
enum class PeopleOutcome {
    Done,

    /** One of the two blocked the other. Never say which. */
    Unavailable,

    /** The account does not exist any more. */
    Gone,
    Failed,
}

/**
 * Following, blocking and removing people from any screen, with the words for what went wrong.
 *
 * ```kotlin
 * val people = rememberPeopleActions()
 * OnvoButton(tr("profile.unblock"), onClick = { people.setBlocked(author, false) })
 * ```
 *
 * A change shows at once on every screen, goes on when the caller leaves, and is taken back when
 * the server refuses it. Ask a guest to sign in first, with `navigator.asMember`.
 */
@Stable
class PeopleActions internal constructor(
    private val services: PeopleServices?,
    private val toasts: ToastCenter,
) {
    /** The own account id, null for a guest. */
    val me: StateFlow<String?> = services?.me ?: MutableStateFlow(null)
    val relationships: StateFlow<Relationships> = services?.follows?.relationships ?: MutableStateFlow(Relationships())

    /** What the share sheet shows of a profile. */
    fun shareItem(person: Author): ShareItem =
        ShareItem(
            ShareItem.Kind.Profile,
            person.toSharePerson(),
            services?.address?.profile(person.username),
            person.bio,
            isOwn = person.id == me.value,
        )

    fun setFollowing(
        person: Author,
        follow: Boolean,
        then: (PeopleOutcome) -> Unit = {},
    ) = change({ it.follows.setFollowing(person, follow) }) { outcome ->
        when (outcome) {
            PeopleOutcome.Done -> Unit
            PeopleOutcome.Unavailable -> toasts.error(Strings.text("profile.follow.unavailable"))
            PeopleOutcome.Gone, PeopleOutcome.Failed -> toasts.error(Strings.text("toast.networkError"))
        }
        then(outcome)
    }

    fun setBlocked(
        person: Author,
        block: Boolean,
        then: (PeopleOutcome) -> Unit = {},
    ) = change({ it.follows.setBlocked(person.id, block) }) { outcome ->
        when {
            outcome != PeopleOutcome.Done -> toasts.error(Strings.text("settings.account.actionError"))
            block -> toasts.success(Strings.text("postMenu.blocked", "username" to person.username))
        }
        then(outcome)
    }

    /** Takes somebody out of the own followers. */
    fun removeFollower(
        person: Author,
        then: (PeopleOutcome) -> Unit = {},
    ) = change({ it.follows.removeFollower(person.id) }) { outcome ->
        if (outcome == PeopleOutcome.Done) {
            toasts.success(Strings.text("people.removed", "username" to person.username))
        } else {
            toasts.error(Strings.text("toast.networkError"))
        }
        then(outcome)
    }

    private fun <T> change(
        send: suspend (PeopleServices) -> AppResult<T, AppError>,
        then: (PeopleOutcome) -> Unit,
    ) {
        val services = services ?: return
        services.scope.launch { then(outcome(send(services))) }
    }

    private fun outcome(result: AppResult<*, AppError>): PeopleOutcome = when (result) {
        is AppResult.Success -> PeopleOutcome.Done
        is AppResult.Failure ->
            when {
                result.error is AppError.Auth.AccountLocked || result.error.isForbidden -> PeopleOutcome.Unavailable
                result.error.isNotFound -> PeopleOutcome.Gone
                else -> PeopleOutcome.Failed
            }
    }
}

@Composable
fun rememberPeopleActions(): PeopleActions {
    val services = peopleServices()
    val toasts = LocalToasts.current
    return remember(services, toasts) { PeopleActions(services, toasts) }
}

/** How the viewer stands to [person] right now, whatever the row was loaded with. */
@Composable
fun rememberRelation(person: Author): Relation {
    val actions = rememberPeopleActions()
    val me by actions.me.collectAsStateWithLifecycle()
    val relationships by actions.relationships.collectAsStateWithLifecycle()
    return Relation.of(person, me, relationships)
}

enum class Relation {
    /** The viewer. */
    Self,
    Blocked,
    None,
    Requested,
    Following,
    ;

    companion object {
        fun of(
            person: Author,
            me: String?,
            relationships: Relationships,
        ): Relation = when {
            person.id == me -> Self
            relationships.isBlocked(person.id) -> Blocked
            else ->
                when (relationships.follow(person)) {
                    FollowState.None -> None
                    FollowState.Requested -> Requested
                    FollowState.Following -> Following
                }
        }
    }
}

/** This person on a preview or a picture that is shared. */
fun Author.toSharePerson(): SharePerson = SharePerson(
    username = username,
    name = name,
    avatarUrl = avatarUrl,
    avatarUrlLarge = avatarUrlLarge,
    isVerified = isVerified,
    membershipBadge = membershipBadge,
    creatorBadge = creatorBadge,
    badges = badges,
    isGuest = isGuest,
)
