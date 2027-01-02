package me.onvo.feature.player.launch

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.design.brand.OnvoWordmark
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.notices.CountedLine
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.ui.FailureAction
import me.onvo.feature.player.ui.PlayerGeometry
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomWait

/** Which hints a waiting player may see, in this order. The first one differs from game to game. */
internal object LaunchTips {
    fun of(
        isOnline: Boolean,
        seed: Int,
    ): List<String> {
        val tips =
            if (isOnline) {
                listOf(
                    "rooms",
                    "minimize",
                    "voice",
                    "corner",
                    "offline",
                )
            } else {
                listOf("minimize", "offline", "corner", "saves")
            }
        val first = seed.mod(tips.size)
        return tips.drop(first) + tips.take(first)
    }
}

/**
 * From the tap to the first frame of the game: what is being opened, how far it is, and a way out
 * that works at any moment.
 *
 * @param progress share of the download, when there is one.
 */
@Composable
internal fun PlayerLaunchScreen(
    state: PlayerState,
    geometry: PlayerGeometry,
    progress: Double?,
    onIntent: (PlayerIntent) -> Unit,
) {
    // The percentage and a hint only help when it takes a while.
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_000)
        isSlow = true
    }
    PlayerCurtain(state, geometry, {
        Column(
            Modifier.fillMaxWidth(),
            Arrangement.spacedBy(OnvoSpacing.lg),
            Alignment.CenterHorizontally,
        ) {
            LaunchProgress(progress, Modifier.widthIn(max = 220.dp).fillMaxWidth())
            val entry = state.session.entry
            if (entry is RoomEntryState.Waiting) {
                WaitStatus(entry)
            } else {
                Text(
                    launchStatus(entry, progress.takeIf { isSlow }),
                    color = OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.meta.tabular(),
                    textAlign = TextAlign.Center,
                )
            }
            if (isSlow && entry !is RoomEntryState.Waiting) LaunchTip(state)
        }
    }) {
        OnvoButton(
            tr("common.cancel"),
            {
                if (state.session.entry.isBusy) onIntent(PlayerIntent.CancelEntry)
                onIntent(PlayerIntent.Close)
            },
            kind = ButtonKind.Glass,
        )
    }
}

@Composable
private fun launchStatus(
    entry: RoomEntryState,
    progress: Double?,
): String = when {
    progress != null && progress < 1 -> tr("player.load.downloading", "percent" to (progress * 100).toInt())
    entry is RoomEntryState.Entering -> tr(if (entry.creating) "player.wait.creating" else "player.wait.joining")
    else -> tr("player.load.opening")
}

@Composable
private fun LaunchTip(state: PlayerState) {
    val tips = remember(state.isOnline, state.game?.id) { LaunchTips.of(state.isOnline, state.game?.id.hashCode()) }
    var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(tips) {
        while (true) {
            delay(6_000)
            turn += 1
        }
    }
    val swap = OnvoTheme.motion.swap()
    AnimatedContent(tips[turn % tips.size], transitionSpec = { swap }, label = "tip") { tip ->
        Text(
            tr("player.tip.$tip"),
            Modifier.widthIn(max = 320.dp).heightIn(min = 40.dp),
            color = OnvoTheme.colors.textTertiary,
            style = OnvoTheme.type.meta,
            textAlign = TextAlign.Center,
        )
    }
}

/** The words of a wait with its countdown, on the launch screen and in the sheet. */
@Composable
internal fun WaitStatus(entry: RoomEntryState.Waiting) {
    val (title, detail) = PlayerText.wait(entry)
    Column(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(6.dp),
        Alignment.CenterHorizontally,
    ) {
        Text(title, color = OnvoTheme.colors.accent, style = OnvoTheme.type.headline, textAlign = TextAlign.Center)
        if (detail != null) {
            Text(detail, color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta, textAlign = TextAlign.Center)
        }
        (entry.wait as? RoomWait.Approval)?.let {
            CountedLine(tr("player.wait.expires"), it.expiresAt, color = OnvoTheme.colors.textSecondary)
        }
    }
}

/** The game did not start or has stopped. There is always something to do about it. */
@Composable
internal fun PlayerFailureScreen(
    state: PlayerState,
    geometry: PlayerGeometry,
    failure: PlayFailure,
    onIntent: (PlayerIntent) -> Unit,
) = PlayerCurtain(state, geometry, {
    Column(
        Modifier.widthIn(max = 380.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterHorizontally,
    ) {
        Icon(
            if (failure == PlayFailure.Offline) OnvoIcon.Offline else OnvoIcon.Alert,
            null,
            size = 28.dp,
            tint = OnvoTheme.colors.textSecondary,
        )
        Text(tr(PlayerWords.failure(failure)), color = OnvoTheme.colors.text, style = OnvoTheme.type.body, textAlign = TextAlign.Center)
    }
}) {
    Column(Modifier.widthIn(max = 340.dp).fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        when (FailureAction.of(failure)) {
            FailureAction.Reload -> BigButton(tr("player.load.reload"), OnvoIcon.Refresh) { onIntent(PlayerIntent.Reload) }
            FailureAction.Retry -> BigButton(tr("player.profile.retry"), OnvoIcon.Refresh) { onIntent(PlayerIntent.Reload) }
            FailureAction.SignIn -> BigButton(tr("auth.login.submit"), null) { onIntent(PlayerIntent.SignIn()) }
            null -> Unit
        }
        OnvoButton(
            tr("player.bar.close"),
            { onIntent(PlayerIntent.Close) },
            kind = ButtonKind.Glass,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }
}

@Composable
private fun BigButton(
    title: String,
    icon: OnvoIcon?,
    onClick: () -> Unit,
) = OnvoButton(title, onClick, icon = icon, size = ButtonSize.Large, fullWidth = true)

/** Blurred art, the game and its creator. The same picture while starting and after a failure. */
@Composable
private fun PlayerCurtain(
    state: PlayerState,
    geometry: PlayerGeometry,
    status: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    val safe = geometry.safeArea
    val side = maxOf(safe.left, safe.right).dp + OnvoSpacing.xl
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CoverBackdrop(state.backdrop, state.title, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.92f))),
            ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = side,
                    end = side,
                    top = maxOf(OnvoSpacing.xl, safe.top.dp),
                    bottom = maxOf(OnvoSpacing.xl, safe.bottom.dp),
                ),
            Alignment.Center,
        ) {
            if (geometry.isShort) {
                Row(
                    Modifier.fillMaxWidth(),
                    Arrangement.spacedBy(OnvoSpacing.xxl),
                    Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f), Alignment.Center) { GameTitle(state, coverWidth = 200) }
                    Below(Modifier.weight(1f), status, actions)
                }
            } else {
                Column(
                    Modifier.fillMaxWidth(),
                    Arrangement.spacedBy(OnvoSpacing.xl),
                    Alignment.CenterHorizontally,
                ) {
                    GameTitle(state, coverWidth = if (geometry.isWide) 360 else 280)
                    Below(Modifier, status, actions)
                }
            }
        }
    }
}

@Composable
private fun Below(
    modifier: Modifier,
    status: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) = Column(modifier, Arrangement.spacedBy(OnvoSpacing.xl), Alignment.CenterHorizontally) {
    status()
    actions()
}

@Composable
private fun GameTitle(
    state: PlayerState,
    coverWidth: Int,
) {
    val game = state.game
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
        OnvoWordmark(height = 18.dp, tint = Color.White.copy(alpha = 0.85f), label = null)
        CoverImage(
            game?.cover,
            state.title,
            Modifier.widthIn(max = coverWidth.dp).fillMaxWidth().shadow(30.dp, OnvoShape.xxl),
            radius = OnvoRadius.xxl,
            isCritical = true,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                state.title,
                Modifier.semantics { heading() },
                color = OnvoTheme.colors.text,
                style = OnvoTheme.type.title,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            state.session.invited?.let {
                Text(
                    PlayerText.roomName(it),
                    color = OnvoTheme.colors.accent,
                    style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                    textAlign = TextAlign.Center,
                )
            }
            val host =
                state.room?.takeIf { !it.isHost }?.hostID?.let { seat -> state.session.people[seat] }
            if (host != null) {
                val hostName = host.displayName?.takeIf { it.isNotBlank() } ?: host.username
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(host.avatarUrl, hostName, size = 24.dp)
                    Text(tr("rooms.host.by"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.label, maxLines = 1)
                    Text(
                        "\u2068$hostName\u2069",
                        color = OnvoTheme.colors.text,
                        style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (game != null) {
                Text(
                    game.creatorProfile.displayName ?: PlayerText.handle(game.creator),
                    color = OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.meta,
                )
            }
            state.activity?.let {
                Text(
                    it,
                    color = OnvoTheme.colors.textTertiary,
                    style = OnvoTheme.type.meta,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
