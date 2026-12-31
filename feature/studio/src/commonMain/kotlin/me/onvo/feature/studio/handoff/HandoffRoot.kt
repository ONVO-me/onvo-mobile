package me.onvo.feature.studio.handoff

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Clock
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.domain.build.AgentBriefing
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.session.SessionGeneration
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Keeps the brief of a plan for the sheet that hands it over. A sheet only knows the ID of its
 * game, and a brief with a picture is too large to be saved with the navigation.
 */
class HandoffDesk {
    private var waiting: Handoff? = null
    private var login = SessionGeneration.current

    fun put(handoff: Handoff) {
        login = SessionGeneration.current
        waiting = handoff
    }

    /** Without a plan the agent gets the game as it is on the server. */
    fun handoff(gameId: String): Handoff {
        if (login != SessionGeneration.current) clear()
        return waiting?.takeIf { it.briefing.game == gameId } ?: Handoff(AgentBriefing(gameId, isRegistered = true))
    }

    fun clear() {
        waiting = null
    }
}

@Composable
internal fun ColumnScope.HandoffRoot(gameId: String) {
    val desk = koinInject<HandoffDesk>()
    val login = SessionGeneration.current
    val handoff = remember(gameId, login) { desk.handoff(gameId) }
    val model = koinViewModel<HandoffViewModel>(key = "handoff-$login-$gameId") { parametersOf(handoff) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val clipboard = koinInject<Clipboard>()
    val sharing = koinInject<ShareLauncher>()
    val play = koinInject<PlayCenter>()
    LifecycleResumeEffect(model) {
        model.onIntent(HandoffIntent.Watch(isInFront = true))
        onPauseOrDispose { model.onIntent(HandoffIntent.Watch(isInFront = false)) }
    }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            if (!model.canDeliver(effect)) return@collect
            when (effect) {
                is HandoffEffect.Copy -> {
                    val until = effect.until
                    if (until == null) clipboard.copy(effect.text) else clipboard.copySecret(effect.text, until - Clock.System.now())
                    haptics.play(Haptic.Success)
                }
                is HandoffEffect.Share ->
                    if (!sharing.share(effect.text, picture = handoff.picture?.bytes)) toasts.error(Strings.text("common.error"))
                HandoffEffect.Connected, HandoffEffect.Arrived -> haptics.play(Haptic.Success)
            }
        }
    }
    HandoffSheet(
        state,
        hasPicture = handoff.picture != null,
        model::onIntent,
        onPlay = { play.open(PlayRequest(gameId, previewVersion = it)) },
        onOpen =
            {
                navigator.dismiss()
                navigator.open(Route.Project(gameId), AppTab.Games)
            },
    )
}
