package me.onvo.feature.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.IconButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.BuildSession
import me.onvo.domain.build.ProjectsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.studio.chat.BuildDesk
import me.onvo.feature.studio.chat.BuildSessionRow
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import org.koin.compose.koinInject

/**
 * One-row shortcut above the Games store shelves when a MindWire AI build chat is actively
 * working, waiting for an answer, or ready to play — dismissible until that chat updates again.
 */
@Composable
internal fun BuildShortcut(
    modifier: Modifier = Modifier,
    sessionStore: SessionStore = koinInject(),
    desk: BuildDesk = koinInject(),
    projects: ProjectsRepository = koinInject(),
) {
    val sessionState by sessionStore.state.collectAsStateWithLifecycle()
    val member = sessionState.member
    val deskState by desk.state.collectAsStateWithLifecycle()
    val closed by desk.closedShortcut.collectAsStateWithLifecycle()
    val projectList by projects.projects.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current

    LaunchedEffect(member?.id) {
        if (member != null) desk.load()
    }

    val shown =
        if (member != null) {
            deskState.sessions
                .sortedByDescending { it.updatedAtRaw }
                .firstNotNullOfOrNull { item ->
                    val state = desk.stateOf(item)
                    val mark = "${item.id}@${item.updatedAtRaw}"
                    if (state in ActiveShortcutStates && mark != closed) Triple(item, state, mark) else null
                }
        } else {
            null
        }

    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn(OnvoMotion.fade()),
        exit = fadeOut(OnvoMotion.fade()),
        modifier = modifier,
    ) {
        shown?.let { (chat, state, mark) ->
            val shape = RoundedCornerShape(OnvoRadius.xxl)
            val colors = OnvoTheme.colors
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = OnvoSpacing.page)
                        .widthIn(max = OnvoSize.readable)
                        .background(colors.card, shape)
                        .border(0.5.dp, colors.hairline, shape)
                        .padding(end = OnvoSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BuildSessionRow(
                    session = chat,
                    state = state,
                    project = projectList.firstOrNull { it.id == chat.game },
                    onClick = { navigator.open(Route.BuildChat(chat.id), AppTab.Games) },
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    icon = OnvoIcon.Close,
                    label = tr("common.close"),
                    onClick = { desk.dismissShortcut(mark) },
                )
            }
        }
    }
}

private val ActiveShortcutStates =
    setOf(
        BuildSession.State.Working,
        BuildSession.State.Waiting,
        BuildSession.State.Ready,
    )
