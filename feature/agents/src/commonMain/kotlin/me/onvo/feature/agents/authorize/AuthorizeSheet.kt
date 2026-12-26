package me.onvo.feature.agents.authorize

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyState
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.agents.parts.QuestionPage
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ColumnScope.AuthorizeRoot(
    url: String,
    viewModel: AuthorizeViewModel = koinViewModel(key = url) { parametersOf(url) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator by rememberUpdatedState(LocalNavigator.current)
    val system = LocalUriHandler.current
    val toasts = LocalToasts.current
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AuthorizeEffect.Return -> {
                    navigator.dismiss()
                    // Straight to the system: the address belongs to another app, also when it is on our site.
                    runCatching { system.openUri(effect.url) }
                        .onFailure { toasts.error(Strings.text("auth.consent.retry")) }
                }
            }
        }
    }
    AuthorizeSheet(state, viewModel::onIntent, navigator::dismiss)
}

/** "Sign in with ONVO" in another app of ours: who asks, which account it gets, yes or no. */
@Composable
internal fun ColumnScope.AuthorizeSheet(
    state: AuthorizeState,
    onIntent: (AuthorizeIntent) -> Unit,
    onClose: () -> Unit,
) {
    val app = state.app
    if (app == null) {
        // Nothing here opens the address. It could lead anywhere.
        EmptyState(
            title = tr("auth.consent.invalid"),
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = OnvoSpacing.xxl),
            message = tr("auth.consent.invalidDescription") + "\n" + tr("auth.consent.retry"),
            icon = OnvoIcon.Lock,
        ) { OnvoButton(tr("common.close"), onClose, kind = ButtonKind.Secondary) }
        return
    }
    val colors = OnvoTheme.colors
    val name = state.me?.let { it.displayName ?: it.username }.orEmpty()
    QuestionPage(
        isTall = false,
        actions = {
            // Side by side the name of the app would not fit.
            OnvoButton(
                tr("auth.consent.continue", "app" to app),
                { onIntent(AuthorizeIntent.Allow) },
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = state.isAllowing,
            )
            OnvoButton(
                tr("confirm.cancel"),
                { onIntent(AuthorizeIntent.Refuse) },
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
                enabled = !state.isAllowing,
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                Box(Modifier.size(76.dp).background(colors.fill, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(OnvoIcon.Computer, label = null, isSolid = true, size = 32.dp, tint = colors.text)
                }
                Avatar(state.me?.avatarUrl, name, Modifier.border(4.dp, colors.sheet, CircleShape), size = 76.dp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                Text(
                    tr("auth.consent.title"),
                    Modifier.semantics { heading() },
                    style = OnvoTheme.type.title,
                    color = colors.text,
                    textAlign = TextAlign.Center,
                )
                Text(
                    tr("auth.consent.question", "app" to app),
                    style = OnvoTheme.type.body,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name, style = OnvoTheme.type.headline, color = colors.text, textAlign = TextAlign.Center)
                state.me?.username?.let {
                    Text(OnvoFormat.leftToRight("@$it"), style = OnvoTheme.type.meta, color = colors.textSecondary)
                }
                if (state.destination != null) {
                    Text(
                        tr("agents.approve.returnTo", "destination" to OnvoFormat.leftToRight(state.destination)),
                        Modifier.padding(top = OnvoSpacing.sm),
                        style = OnvoTheme.type.meta,
                        color = colors.textTertiary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (state.hasFailed) {
                Hint(
                    tr("auth.consent.error"),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    icon = OnvoIcon.Alert,
                    tone = HintTone.Danger,
                )
            }
        }
    }
}
