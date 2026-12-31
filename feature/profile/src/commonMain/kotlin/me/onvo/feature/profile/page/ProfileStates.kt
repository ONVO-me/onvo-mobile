package me.onvo.feature.profile.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.core.error.isOffline
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileLook
import me.onvo.feature.profile.page.ProfileContract.Problem
import me.onvo.navigation.AppTab
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.picker.GamePicker
import me.onvo.shared.posts.list.PostSkeletons

/** A profile that can not be shown, and why. */
@Composable
internal fun ProfileMissing(
    problem: Problem,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val home: @Composable () -> Unit = {
        OnvoButton(tr("profile.notFound.backTimeline"), { navigator.open(null, AppTab.Home) }, kind = ButtonKind.Secondary)
    }
    val again: @Composable () -> Unit = {
        OnvoButton(tr("timeline.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
    }
    Box(modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        when (problem) {
            Problem.NotFound ->
                EmptyState(tr("profile.notFound.title"), art = EmptyArt.Search, message = tr("profile.notFound.message")) { home() }
            is Problem.Closed ->
                EmptyState(
                    tr("profile.unavailable.title", "username" to problem.username),
                    art = EmptyArt.Locked,
                    message = tr("profile.unavailable.${problem.status.name.lowercase()}"),
                ) { home() }
            is Problem.Failed ->
                if (problem.error.isOffline) {
                    EmptyState(tr("profile.offline.title"), art = EmptyArt.Offline, message = tr("profile.offline.text")) { again() }
                } else {
                    EmptyState(tr("profile.error.title"), art = EmptyArt.Broken, message = tr("error.hint")) { again() }
                }
        }
    }
}

/** What stands in place of the lists of a profile that is not open. */
@Composable
internal fun ProfileClosed(
    access: Profile.Access,
    modifier: Modifier = Modifier,
) = EmptyState(
    title =
        tr(
            when (access) {
                Profile.Access.Blocked -> "profile.blockedThreads"
                Profile.Access.Requested -> "privacy.pending"
                Profile.Access.Locked, Profile.Access.Open -> "privacy.locked"
            },
        ),
    modifier = modifier,
    art = EmptyArt.Locked,
)

/** An empty tab says what belongs there, and leads to it. */
@Composable
internal fun ProfileEmpty(
    tab: ProfileTab,
    username: String,
    isSelf: Boolean,
    look: ProfileLook? = null,
) {
    val navigator = LocalNavigator.current
    when {
        tab == ProfileTab.Answers ->
            EmptyState(
                tr("profile.empty.answers.title"),
                art = EmptyArt.Inbox,
                message = if (isSelf) tr("profile.empty.answers.own") else tr("profile.empty.answers.other", "username" to username),
            ) {
                if (isSelf) {
                    OnvoButton(tr("profile.empty.answers.share"), { navigator.present(Sheet.MyLink) }, icon = OnvoIcon.Share)
                }
            }
        tab == ProfileTab.Saved ->
            EmptyState(tr("profile.empty.saved.title"), art = EmptyArt.Bookmarks, message = tr("profile.empty.saved.text")) {
                OnvoButton(tr("profile.empty.saved.action"), { navigator.open(null, AppTab.Home) }, kind = ButtonKind.Secondary)
            }
        isSelf ->
            Column(
                Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                FirstMessageCard(username = username, look = look)
                OnvoButton(
                    title = tr("profile.empty.own.write"),
                    onClick = { navigator.present(Sheet.Compose(ComposeDraft())) },
                    icon = OnvoIcon.Compose,
                    kind = ButtonKind.Secondary,
                    fullWidth = true,
                )
                LinkSteps()
            }
        else ->
            EmptyState(
                tr("profile.empty.posts.title"),
                art = EmptyArt.Timeline,
                message = tr("profile.empty.posts.text", "username" to username),
            ) {
                OnvoButton(
                    tr("dm.message"),
                    { navigator.asMember(SignInReason.Messages) { navigator.open(Route.Direct(username)) } },
                    icon = OnvoIcon.Chat,
                    kind = ButtonKind.Secondary,
                )
            }
    }
}

/** The part below the name while the profile loads. */
@Composable
internal fun ProfileSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().skeleton(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
        SkeletonText(lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            repeat(2) { SkeletonBox(Modifier.weight(1f).height(44.dp), radius = 22.dp) }
        }
        PostSkeletons(Modifier.padding(top = OnvoSpacing.lg))
    }
}

/** Two ways to a first post: with words, or with a game. */
@Composable
private fun OwnStart() {
    val navigator = LocalNavigator.current
    var picksGame by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
        OnvoButton(tr("profile.empty.own.write"), { navigator.present(Sheet.Compose(ComposeDraft())) }, icon = OnvoIcon.Compose)
        OnvoButton(tr("profile.empty.own.game"), { picksGame = true }, icon = OnvoIcon.Games, kind = ButtonKind.Plain)
    }
    if (picksGame) {
        GamePicker(onPick = {
            navigator.present(Sheet.Compose(ComposeDraft(gameId = it.id)))
        }, onDismiss = { picksGame = false }, allowsRooms = false)
    }
}
