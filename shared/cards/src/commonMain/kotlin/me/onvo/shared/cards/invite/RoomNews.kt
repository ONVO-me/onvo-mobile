package me.onvo.shared.cards.invite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import me.onvo.core.text.Strings
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Toast
import me.onvo.design.controls.pressable
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.play.PlayStage
import me.onvo.domain.rooms.AttachResult
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.OpenedInvite
import me.onvo.domain.session.member
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.shared.cards.CardServices
import me.onvo.shared.cards.cardServices
import me.onvo.shared.cards.game.GameWords

/**
 * Mount it once, above the tabs. It says that the room of an answered invitation is open, and what
 * became of a room that was opened for an invitation or a chat.
 *
 * @param isCovered a sheet or a story lies over the tabs. The message goes above it then.
 */
@Composable
fun RoomNews(
    updates: LiveUpdates,
    isCovered: Boolean,
    modifier: Modifier = Modifier,
) {
    val services = cardServices() ?: return
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val opened by services.invites.opened.collectAsStateWithLifecycle()
    val stage by services.play.stage.collectAsStateWithLifecycle()
    val newest = opened.firstOrNull()
    val showsBanner = !isCovered && stage != PlayStage.FullScreen

    fun join(news: OpenedInvite) {
        services.invites.showed(news)
        navigator.present(Sheet.RoomPreview(news.invite.game, news.room))
    }

    AskForAnswers(services, updates)
    ErrandNews(services)
    LaunchedEffect(newest) {
        val news = newest ?: return@LaunchedEffect
        haptics.success()
        if (showsBanner) return@LaunchedEffect
        val title = news.message()
        val action = Toast.Action(Strings.text("rooms.join")) { join(news) }
        toasts.show(Toast(title, detail = news.invite.title.takeIf { news.invite.host != null }, icon = OnvoIcon.Door, action = action))
        services.invites.showed(news)
    }

    // Keeps the words while the banner leaves.
    var shown by remember { mutableStateOf(newest) }
    val motion = OnvoTheme.motion
    if (newest != null) shown = newest
    Box(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing), Alignment.TopCenter) {
        AnimatedVisibility(
            newest != null && showsBanner,
            enter = if (motion.isReduced) fadeIn(motion.fade()) else fadeIn(motion.fade()) + slideInVertically(motion.layout()) { -it },
            exit = if (motion.isReduced) fadeOut(motion.fade()) else fadeOut(motion.fade()) + slideOutVertically(motion.layout()) { -it },
        ) {
            shown?.let { news -> RoomOpenBanner(news, onJoin = { join(news) }, onClose = { services.invites.showed(news) }) }
        }
    }
}

/** Reads the answered invitations when the app comes to the front, and when the server has news. */
@Composable
private fun AskForAnswers(
    services: CardServices,
    updates: LiveUpdates,
) {
    val session by services.session.state.collectAsStateWithLifecycle()
    val account = session.member?.id
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(account, lifecycle) {
        if (account == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            services.invites.checkAnswered()
            updates.changes(AccountTopics.Notifications).collect { services.invites.checkAnswered(isNews = true) }
        }
    }
}

@Composable
private fun ErrandNews(services: CardServices) {
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val result by services.errands.result.collectAsStateWithLifecycle()
    LaunchedEffect(result) {
        when (val result = result) {
            null -> return@LaunchedEffect
            is RoomErrand.Result.Done -> {
                haptics.success()
                toasts.success(
                    when (val purpose = result.errand.purpose) {
                        is RoomErrand.Purpose.Invite -> Strings.text("invite.manage.attached")
                        is RoomErrand.Purpose.Chat -> Strings.text("invite.sentTo", "name" to purpose.name)
                    },
                )
            }
            is RoomErrand.Result.Failed -> {
                haptics.failure()
                val purpose = result.errand.purpose
                val text =
                    when {
                        // A new release ends the invitation. Trying again can not help.
                        result.problem == AttachResult.Outdated -> "invite.manage.release"
                        purpose is RoomErrand.Purpose.Chat -> "invite.failed"
                        purpose is RoomErrand.Purpose.Invite && purpose.source is InviteSource.Story -> "stories.invite.attachError"
                        else -> "invite.manage.failed"
                    }
                val again = Toast.Action(Strings.text("stories.viewer.retry")) { services.errands.retry(result) }
                toasts.show(
                    Toast(Strings.text(text), style = Toast.Style.Error, action = again.takeIf { result.problem != AttachResult.Outdated }),
                )
            }
        }
        result?.let(services.errands::told)
    }
}

private fun OpenedInvite.message(): String {
    val host = invite.host ?: return GameWords.line(Strings.text("rooms.state.open"), invite.title)
    return Strings.text("invite.opened", "name" to host.name)
}

/** The host's face, what happened, and the way in. It stays for eight seconds, or until it is swiped up. */
@Composable
fun RoomOpenBanner(
    news: OpenedInvite,
    onJoin: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = news.invite.host
    val title = if (host == null) GameWords.line(tr("rooms.state.open"), news.invite.title) else tr("invite.opened", "name" to host.name)
    var drag by remember(news) { mutableFloatStateOf(0f) }
    var isHeld by remember(news) { mutableStateOf(false) }
    val offset by animateFloatAsState(drag, OnvoTheme.motion.control())
    // Finding the button takes longer with TalkBack.
    val stay =
        LocalAccessibilityManager.current
            ?.calculateRecommendedTimeoutMillis(STAY_MILLIS, containsIcons = true, containsText = true, containsControls = true)
            ?: STAY_MILLIS
    LaunchedEffect(news, isHeld) {
        if (isHeld) return@LaunchedEffect
        delay(stay)
        onClose()
    }
    val texts: @Composable (Modifier) -> Unit = { place ->
        Row(
            place.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            if (host != null) Avatar(host.avatar, host.name, size = 40.dp, isLive = true)
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Text(title, style = OnvoTheme.type.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (host != null) {
                    Text(
                        news.invite.title,
                        style = OnvoTheme.type.meta,
                        color = OnvoTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    val button: @Composable () -> Unit = { OnvoButton(tr("rooms.join"), onJoin, size = ButtonSize.Small) }
    Box(
        modifier
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs)
            .offset { IntOffset(0, (if (isHeld) drag else offset).roundToInt()) }
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .glass(GlassVariant.Regular, OnvoShape.card, isInteractive = true)
            .draggable(
                rememberDraggableState { drag = (drag + it).coerceAtMost(0f) },
                Orientation.Vertical,
                onDragStarted = { isHeld = true },
                onDragStopped = { speed ->
                    isHeld = false
                    if (drag < -SWIPE || speed < -FLING) onClose() else drag = 0f
                },
            ).semantics {
                dismiss {
                    onClose()
                    true
                }
            }.pressable(scale = 1f, onClick = onJoin)
            .padding(OnvoSpacing.md),
    ) {
        if (isLargeText()) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                texts(Modifier.fillMaxWidth())
                button()
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                texts(Modifier.weight(1f))
                button()
            }
        }
    }
}

/** Pixels, and pixels per second, that count as "away with it". */
private const val SWIPE = 50f
private const val FLING = 600f

private const val STAY_MILLIS = 8_000L
