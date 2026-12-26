package me.onvo.feature.auth.links

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.ButtonKind
import me.onvo.design.components.EmptyArt
import me.onvo.design.controls.ButtonSize
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.feature.auth.parts.AuthColumn
import me.onvo.feature.auth.parts.leftToRight
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AuthorizeRoot(url: String) {
    val model = koinViewModel<AuthorizeViewModel>(key = url) { parametersOf(url) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val browser = LocalUriHandler.current
    val haptics = rememberHaptics()
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is AuthorizeEffect.GoTo -> {
                    haptics.tap()
                    navigator.dismiss()
                    // Straight to the system: the address belongs to another app, also when it is on our site.
                    runCatching { browser.openUri(effect.url) }
                }
            }
        }
    }
    AuthorizeScreen(state, model::onIntent, navigator::dismiss)
}

/** "Sign in with ONVO" in another app of ours: who asks, which account it gets, yes or no. */
@Composable
fun AuthorizeScreen(
    state: AuthorizeState,
    onIntent: (AuthorizeIntent) -> Unit,
    onClose: () -> Unit,
) {
    val app = state.appName
    val account = state.account
    if (app == null || account == null) {
        // Nothing here opens the address. It could lead anywhere.
        val text = tr("auth.consent.invalidDescription") + "\n" + tr("auth.consent.retry")
        LinkOutcome(OutcomeArt.Bad(EmptyArt.Locked), tr("auth.consent.invalid"), text) {
            OnvoButton(tr("common.close"), onClose, kind = ButtonKind.Secondary, size = ButtonSize.Large, fullWidth = true)
        }
    } else {
        Question(app, account, state, onIntent)
    }
}

@Composable
private fun Question(
    app: String,
    account: Author,
    state: AuthorizeState,
    onIntent: (AuthorizeIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = AuthColumn).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                Box(Modifier.size(84.dp).padding(4.dp).background(colors.fill, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(OnvoIcon.Computer, null, isSolid = true, size = 32.dp)
                }
                Box(Modifier.size(84.dp).background(colors.sheet, CircleShape), contentAlignment = Alignment.Center) {
                    Avatar(url = account.avatarUrl, name = account.name, size = 76.dp)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                Text(
                    tr("auth.consent.title"),
                    style = OnvoTheme.type.title,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    tr("auth.consent.question", "app" to app),
                    style = OnvoTheme.type.body,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(account.name, style = OnvoTheme.type.headline, textAlign = TextAlign.Center)
                Text(leftToRight("@${account.username}"), style = OnvoTheme.type.meta, color = colors.textSecondary)
            }
            if (state.hasFailed) Hint(tr("auth.consent.error"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
            // Side by side the name of the app would not fit.
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                OnvoButton(
                    title = tr("auth.consent.continue", "app" to app),
                    onClick = { onIntent(AuthorizeIntent.Approve) },
                    size = ButtonSize.Large,
                    fullWidth = true,
                    isLoading = state.isWorking,
                )
                OnvoButton(
                    title = tr("confirm.cancel"),
                    onClick = { onIntent(AuthorizeIntent.Refuse) },
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Large,
                    fullWidth = true,
                    enabled = !state.isWorking,
                )
            }
        }
    }
}
