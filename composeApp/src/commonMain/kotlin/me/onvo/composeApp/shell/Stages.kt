package me.onvo.composeApp.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.design.brand.OnvoMark
import me.onvo.design.components.EmptyArt
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * Goes on where the splash screen of the system ends, without a visible change. A spinner only
 * appears when the start takes longer than it should.
 */
@Composable
internal fun LaunchScreen() {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_200)
        isSlow = true
    }
    val spinner by animateFloatAsState(if (isSlow) 0.7f else 0f, OnvoMotion.fade())
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        OnvoMark(height = 44.dp, tint = OnvoTheme.colors.text, label = "ONVO")
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp).alpha(spinner)) { if (isSlow) Spinner() }
    }
}

/**
 * Takes the place of the whole app where the server refuses it. Coming back to the app asks
 * again, so somebody who has traveled on does not have to do anything.
 */
@Composable
internal fun RegionScreen(
    onRetry: suspend () -> Unit,
    launch: (suspend () -> Unit) -> Unit,
) {
    val links = LocalUriHandler.current
    var isAsking by remember { mutableStateOf(false) }
    Message(tr("games.region.title"), tr("games.region.body"), art = EmptyArt.Locked) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(
                title = tr("common.retry"),
                icon = OnvoIcon.Refresh,
                isLoading = isAsking,
                onClick = {
                    isAsking = true
                    launch {
                        try {
                            onRetry()
                        } finally {
                            isAsking = false
                        }
                    }
                },
            )
            OnvoButton(tr("auth.menu.support"), kind = ButtonKind.Plain, onClick = { links.openUri("mailto:support@onvo.me") })
        }
    }
}

/** Until the sign-in feature offers its welcome screen. */
@Composable
internal fun WelcomePlaceholder(onLookAround: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
            OnvoMark(height = 44.dp, label = "ONVO")
            OnvoButton(tr("shell.lookAround"), onLookAround)
        }
    }
}
