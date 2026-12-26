package me.onvo.composeApp.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalBottomInset
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason

/** The first screen of a tab. Inbox and You make sense with an account only. */
@Composable
internal fun TabRoot(
    tab: AppTab,
    content: (@Composable () -> Unit)?,
) {
    val isMember by LocalNavigator.current.isMember.collectAsStateWithLifecycle()
    when {
        !isMember && tab == AppTab.Inbox -> GuestInvitation(SignInReason.Messages)
        !isMember && tab == AppTab.You -> GuestInvitation(SignInReason.Profile)
        content != null -> content()
        else -> MissingPage(tr(tab.title))
    }
}

/** What a guest sees in a tab that only makes sense with an account. */
@Composable
private fun GuestInvitation(reason: SignInReason) {
    val navigator = LocalNavigator.current
    val key = "shell.guest." + reason.name.lowercase()
    Message(
        art = if (reason == SignInReason.Messages) EmptyArt.Inbox else EmptyArt.Profile,
        title = tr("$key.title"),
        message = tr("$key.message"),
        action = { OnvoButton(tr("shell.guest.signIn"), onClick = { navigator.present(Sheet.SignIn(reason)) }) },
    )
}

/** Stands in for a page that no feature offers. */
@Composable
internal fun MissingPage(title: String = tr("shell.missing.title")) = Message(title, tr("shell.missing.message"), icon = OnvoIcon.Hourglass)

/** One thing to say in the middle of a page, with at most one thing to do about it. */
@Composable
internal fun Message(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    art: EmptyArt? = null,
    icon: OnvoIcon? = null,
    action: (@Composable () -> Unit)? = null,
) {
    // Large text on a phone on its side is taller than the page.
    BoxWithConstraints(modifier.fillMaxSize().padding(bottom = LocalBottomInset.current)) {
        Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight), Alignment.Center) {
            EmptyState(title, art = art, icon = icon, message = message.ifEmpty { null }, action = action)
        }
    }
}
