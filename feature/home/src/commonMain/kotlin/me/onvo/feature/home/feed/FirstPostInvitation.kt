package me.onvo.feature.home.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.shared.posts.list.readable

/** The feed when nobody has posted anything yet. */
@Composable
internal fun FirstPostInvitation(
    onWrite: () -> Unit,
    onGame: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsState()
    Column(modifier.readable().padding(horizontal = OnvoSpacing.page), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
        EmptyState(tr("feed.empty.first.title"), art = EmptyArt.Timeline, message = tr("feed.empty.first.text")) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
                if (isMember) {
                    OnvoButton(tr("page.share"), { navigator.open(null, AppTab.Link) }, icon = OnvoIcon.Link)
                    OnvoButton(tr("feed.empty.first.write"), onWrite, icon = OnvoIcon.Compose, kind = ButtonKind.Secondary)
                } else {
                    OnvoButton(tr("feed.empty.first.write"), onWrite, icon = OnvoIcon.Compose)
                    if (onGame != null) {
                        OnvoButton(tr("feed.empty.first.game"), onGame, icon = OnvoIcon.Games, kind = ButtonKind.Secondary)
                    }
                }
            }
        }
        Guide()
    }
}

@Composable
private fun Guide() {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (isOpen) 180f else 0f, OnvoTheme.motion.control(), label = "turn")
    val state = tr(if (isOpen) "posts.a11y.open" else "posts.a11y.closed")
    Column(
        Modifier.fillMaxWidth().background(OnvoTheme.colors.card, OnvoShape.card).padding(horizontal = OnvoSpacing.lg, vertical = 6.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = OnvoSize.touch)
                .pressable(onClick = { isOpen = !isOpen })
                .semantics { stateDescription = state },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr("feed.guide.title"), Modifier.weight(1f), style = OnvoTheme.type.label, color = OnvoTheme.colors.text)
            Icon(
                OnvoIcon.ChevronDown,
                null,
                Modifier.graphicsLayer { rotationZ = turn },
                size = 18.dp,
                tint = OnvoTheme.colors.textSecondary,
            )
        }
        AnimatedVisibility(isOpen, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Column(Modifier.padding(vertical = OnvoSpacing.sm), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                Line(OnvoIcon.Image, "feed.guide.photo")
                Line(OnvoIcon.Games, "feed.guide.game")
                Line(OnvoIcon.Door, "feed.guide.room")
            }
        }
    }
}

@Composable
private fun Line(
    icon: OnvoIcon,
    key: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Icon(icon, null, size = 20.dp, tint = OnvoTheme.colors.accent)
        Text(tr(key), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}
