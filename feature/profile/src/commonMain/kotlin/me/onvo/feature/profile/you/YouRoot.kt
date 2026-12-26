package me.onvo.feature.profile.you

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.state.value
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.profile.page.ProfileRoot
import me.onvo.feature.profile.page.ProfileTarget
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import org.koin.compose.koinInject

/** The last tab: the own profile with the ways to everything that has no tab, or an invitation for guests. */
@Composable
fun YouRoot() {
    val session by koinInject<SessionStore>().state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    when (val viewer = session) {
        is SessionState.Member -> {
            var isMenuOpen by rememberSaveable { mutableStateOf(false) }
            // The ID survives a new username.
            ProfileRoot(ProfileTarget(viewer.id, isRoot = true)) { modifier ->
                YouShortcuts({ it.open(navigator) }, { isMenuOpen = true }, modifier)
            }
            if (isMenuOpen) MenuRoot { isMenuOpen = false }
        }
        SessionState.Launching -> Unit
        SessionState.Guest, SessionState.SignedOut ->
            GuestScreen(
                onSignIn = { navigator.present(Sheet.SignIn(SignInReason.Profile)) },
                onOpen = { it.open(navigator) },
            )
    }
}

@Composable
private fun MenuRoot(onDismiss: () -> Unit) {
    val navigator = LocalNavigator.current
    val signOut = koinInject<SignOut>()
    val status by koinInject<MembershipRepository>().status.collectAsStateWithLifecycle()
    val counts by koinInject<AccountBadges>().counts.collectAsStateWithLifecycle()
    val playing by koinInject<PlayCenter>().nowPlaying.collectAsStateWithLifecycle()
    YouMenuSheet(
        plan = status.value?.tier,
        unread = counts.notificationBadge,
        isInRoom = playing?.roomId != null,
        onOpen = {
            onDismiss()
            it.open(navigator)
        },
        onSignOut = {
            onDismiss()
            signOut()
        },
        onDismiss = onDismiss,
    )
}
