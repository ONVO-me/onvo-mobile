package me.onvo.shared.people

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoryPerson
import me.onvo.domain.stories.StoryTray
import me.onvo.navigation.PublicAddress
import org.koin.mp.KoinPlatform

/** What the faces, rows and buttons of this module need to know. One for the whole app. */
@Stable
class PeopleServices(
    session: SessionStore,
    val people: PeopleRepository,
    val follows: FollowsRepository,
    stories: StateFlow<StoryTray>,
    internal val address: PublicAddress,
    /** Lives as long as the app and runs on the main thread: a follow goes on when its row leaves the screen. */
    internal val scope: CoroutineScope,
) {
    /** The own account id, null for a guest. */
    val me: StateFlow<String?> =
        session.state.map { it.member?.id }.stateIn(
            scope,
            SharingStarted.Eagerly,
            session.state.value.member
                ?.id,
        )

    /** Everybody with a running story, by account id. */
    internal val storyPeople: StateFlow<Map<String, StoryPerson>> =
        combine(stories, me, follows.relationships) { tray, me, relationships ->
            val rings = tray.rings(me, relationships.blocked)
            (rings.others + listOfNotNull(rings.own)).associateBy { it.id }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())
}

/** Replaces the services of the app, for tests. */
val LocalPeopleServices = staticCompositionLocalOf<PeopleServices?> { null }

/**
 * Null in pictures of screens, where no app is running. People look as they were loaded then, and
 * their buttons do nothing.
 */
@Composable
internal fun peopleServices(): PeopleServices? = LocalPeopleServices.current ?: KoinPlatform.getKoinOrNull()?.getOrNull<PeopleServices>()
