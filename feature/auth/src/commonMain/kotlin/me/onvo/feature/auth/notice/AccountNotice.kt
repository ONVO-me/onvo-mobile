package me.onvo.feature.auth.notice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.session.LoginEnding
import me.onvo.feature.auth.parts.mailMessage
import me.onvo.feature.auth.parts.rememberSupport
import me.onvo.feature.auth.signin.KnownFace
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.SignInReason
import org.koin.compose.viewmodel.koinViewModel

/** What the app has to say about the account, above the tabs. Takes no room when there is nothing. */
@Composable
fun AccountNoticeRoot() {
    val model = koinViewModel<AccountNoticeViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val tab by navigator.tab.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val language = LocalLanguage.current
    LaunchedEffect(model, language) {
        model.effects.collect { effect ->
            when (effect) {
                AccountNoticeEffect.MailSent -> {
                    haptics.success()
                    toasts.success(Strings.text("verifyBanner.sent", language))
                }
                is AccountNoticeEffect.MailNotSent -> {
                    haptics.failure()
                    toasts.error(effect.problem.mailMessage(language))
                }
            }
        }
    }
    AccountNotice(
        state = state,
        showsMail = tab == AppTab.Home,
        onIntent = model::onIntent,
        onSignIn = { navigator.asMember(SignInReason.General) {} },
        onSupport = rememberSupport(),
    )
}

@Composable
fun AccountNotice(
    state: AccountNoticeState,
    showsMail: Boolean,
    onIntent: (AccountNoticeIntent) -> Unit,
    onSignIn: () -> Unit,
    onSupport: () -> Unit,
) {
    val notice = when {
        state.ending != null -> Notice.Ended(state.ending, state.face)
        state.asksForEmail && showsMail -> Notice.Mail
        else -> null
    }
    AnimatedVisibility(
        visible = notice != null,
        enter = expandVertically(OnvoMotion.layout()) + fadeIn(OnvoMotion.fade()),
        exit = shrinkVertically(OnvoMotion.layout()) + fadeOut(OnvoMotion.fade()),
    ) {
        // On the way out there is nothing left to say, but the card still has to leave.
        val shown = androidx.compose.runtime.remember { arrayOfNulls<Notice>(1) }
        if (notice != null) shown[0] = notice
        when (val card = shown[0]) {
            is Notice.Ended -> EndedCard(card, { onIntent(AccountNoticeIntent.CloseEnding) }, onSignIn, onSupport)
            Notice.Mail -> MailCard(state.isSending, onIntent)
            null -> Unit
        }
    }
}

private sealed interface Notice {
    data class Ended(val ending: LoginEnding, val face: KnownFace?) : Notice

    data object Mail : Notice
}

/** The server ended the login. The app stays open as for any guest. */
@Composable
private fun EndedCard(
    notice: Notice.Ended,
    onClose: () -> Unit,
    onSignIn: () -> Unit,
    onSupport: () -> Unit,
) {
    val isBlocked = notice.ending == LoginEnding.Blocked
    val face = notice.face.takeUnless { isBlocked }
    val text = when {
        isBlocked -> tr("auth.ended.blocked")
        face != null -> tr("auth.ended.expiredAs", "name" to face.name)
        else -> tr("auth.ended.expired")
    }
    NoticeCard(
        title = tr("auth.ended.title"),
        text = text,
        picture = {
            if (face != null) Avatar(url = face.avatarUrl, name = face.name, size = 44.dp) else RoundIcon(if (isBlocked) OnvoIcon.Lock else OnvoIcon.SignOut)
        },
    ) {
        if (isBlocked) {
            OnvoButton(tr("auth.menu.support"), onSupport, kind = ButtonKind.Inverse, size = ButtonSize.Small)
        } else {
            OnvoButton(tr("auth.ended.signIn"), onSignIn, size = ButtonSize.Small)
        }
        OnvoButton(tr("auth.ended.later"), onClose, kind = ButtonKind.Secondary, size = ButtonSize.Small)
    }
}

@Composable
private fun MailCard(
    isSending: Boolean,
    onIntent: (AccountNoticeIntent) -> Unit,
) = NoticeCard(tr("verifyBanner.title"), tr("verifyBanner.text"), { RoundIcon(OnvoIcon.Mail) }) {
    OnvoButton(
        title = tr("verifyBanner.resend"),
        onClick = { onIntent(AccountNoticeIntent.SendMail) },
        kind = ButtonKind.Inverse,
        size = ButtonSize.Small,
        isLoading = isSending,
    )
    OnvoButton(
        title = tr("verifyBanner.later"),
        onClick = { onIntent(AccountNoticeIntent.Later) },
        kind = ButtonKind.Plain,
        size = ButtonSize.Small,
        enabled = !isSending,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoticeCard(
    title: String,
    text: String,
    picture: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().background(OnvoTheme.colors.canvas).padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .widthIn(max = OnvoSize.readable)
                .fillMaxWidth()
                .background(OnvoTheme.colors.card, OnvoShape.card)
                .padding(OnvoSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            if (LocalDensity.current.fontScale < 1.5f) picture()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                Column(
                    Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(title, style = OnvoTheme.type.headline, modifier = Modifier.semantics { heading() })
                    Text(text, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) { actions() }
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: OnvoIcon) =
    Box(Modifier.size(44.dp).background(OnvoTheme.colors.accentSoft, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, size = 22.dp, tint = OnvoTheme.colors.accent)
    }
