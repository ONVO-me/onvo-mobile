package me.onvo.composeApp.shell

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.composeApp.features
import me.onvo.core.error.text
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.ToastCenter
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameLinksStore
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.media.MusicPlayer
import me.onvo.domain.membership.GiftsRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.studio.chat.BuildDesk
import me.onvo.navigation.Feature
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.LocalSlots
import me.onvo.navigation.Sheet
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import me.onvo.platform.network.NetworkStatus
import org.koin.compose.koinInject

/** Everything inside the theme: who is here decides what fills the window. */
@Composable
internal fun OnvoApp(
    shell: ShellViewModel,
    modifier: Modifier = Modifier,
    offered: List<Feature> = features,
    session: SessionStore = koinInject(),
    badges: AccountBadges = koinInject(),
    play: PlayCenter = koinInject(),
    music: MusicPlayer = koinInject(),
    network: NetworkStatus = koinInject(),
    toasts: ToastCenter = koinInject(),
    games: GamesRepository = koinInject(),
    gameLinks: GameLinksStore = koinInject(),
    gifts: GiftsRepository = koinInject(),
    buildDesk: BuildDesk = koinInject(),
) {
    val router = shell.router
    val screens = remember(offered) { Screens(offered) }
    val links = rememberLinks(router, toasts)
    LifecycleEventEffect(Lifecycle.Event.ON_START) { shell.cameToFront() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { shell.left() }

    val stage by shell.stage.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        LocalNavigator provides router,
        LocalSlots provides screens.slots,
        LocalUriHandler provides links,
    ) {
        OnvoSheetHost(modifier.background(OnvoTheme.colors.canvas), toasts) {
            Crossfade(stage, animationSpec = OnvoMotion.fade()) { shown ->
                Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) {
                    when (shown) {
                        Stage.Launching -> LaunchScreen()
                        Stage.Welcome -> Welcome(screens) { session.lookAround() }
                        Stage.RegionBlocked -> Region(session)
                        Stage.Open -> {
                            val state by session.state.collectAsStateWithLifecycle()
                            val prompt by shell.profilePrompt.collectAsStateWithLifecycle()
                            val counts by badges.counts.collectAsStateWithLifecycle()
                            val playStage by play.stage.collectAsStateWithLifecycle()
                            val hasMusic by
                                remember(music) { music.state.map { it.current != null }.distinctUntilChanged() }
                                    .collectAsStateWithLifecycle(false)
                            val isOnline by network.isOnline.collectAsStateWithLifecycle()
                            val webPage by session.webPage.collectAsStateWithLifecycle()
                            val dialog by session.dialog.collectAsStateWithLifecycle()
                            val hasSheets by
                                remember(router) { router.place.map { it.sheets.isNotEmpty() }.distinctUntilChanged() }
                                    .collectAsStateWithLifecycle(false)
                            var pendingGiftOrder by remember(state.member?.id) { mutableStateOf<String?>(null) }
                            LaunchedEffect(state.member?.id) {
                                if (state.member == null) return@LaunchedEffect
                                val res = gifts.pending()
                                if (res is AppResult.Success) {
                                    pendingGiftOrder = res.value.firstOrNull { !it.seen }?.order
                                }
                            }
                            LaunchedEffect(pendingGiftOrder, playStage, !hasSheets) {
                                val order = pendingGiftOrder ?: return@LaunchedEffect
                                if (playStage == PlayStage.FullScreen || hasSheets) return@LaunchedEffect
                                delay(600)
                                if (pendingGiftOrder == order) {
                                    pendingGiftOrder = null
                                    router.present(Sheet.GiftArrival(order))
                                }
                            }
                            val deskState by buildDesk.state.collectAsStateWithLifecycle()
                            val linksState by gameLinks.state.collectAsStateWithLifecycle()
                            LaunchedEffect(state.member?.id, counts.notificationBadge) {
                                if (state.member != null) gameLinks.refreshQuietly()
                            }
                            AppShell(
                                router = router,
                                screens = screens,
                                status =
                                    ShellStatus(
                                        me = state.member?.author,
                                        counts = counts,
                                        buildBadge = if (deskState.sessions.isEmpty()) 0 else buildDesk.badge,
                                        linkBadge = if (state.member != null) linksState.totalNew else 0,
                                        stage = playStage,
                                        hasMusic = hasMusic,
                                        isOnline = isOnline,
                                    ),
                            )
                            ServerMessages(
                                webPage = webPage,
                                dialog = dialog,
                                profilePrompt = prompt,
                                viewer = state.member?.author,
                                isPlus = state.member?.permissions?.isPlus == true,
                                isFree = playStage != PlayStage.FullScreen && !hasSheets,
                                onSeen = session::dismissNotice,
                                onSkipWebPage = session::skipWebPage,
                                onDismissProfilePrompt = shell::dismissProfilePrompt,
                            )
                            GameSwitchDialog(play, games)
                            SlotContent(Slot.RoomNews)
                        }
                    }
                }
            }
        }
    }
}

/** Addresses in texts go the same way as every other link: ours stay in the app. */
@Composable
private fun rememberLinks(
    router: OnvoRouter,
    toasts: ToastCenter,
): UriHandler {
    val system by rememberUpdatedState(LocalUriHandler.current)
    DisposableEffect(router) {
        router.outside = { address ->
            val isOpen = isSafeOutside(address) && runCatching { system.openUri(address) }.isSuccess
            if (!isOpen) toasts.info(Strings.text("shell.noApp"))
        }
        onDispose { router.outside = {} }
    }
    return remember(router) {
        object : UriHandler {
            override fun openUri(uri: String) = router.openUrl(uri)
        }
    }
}

/** Texts and messages come from other people. An address must not start anything but these. */
internal fun isSafeOutside(address: String): Boolean =
    address.substringBefore(':', missingDelimiterValue = "").lowercase() in setOf("https", "http", "mailto", "tel", "sms", "market")

@Composable
private fun Welcome(
    screens: Screens,
    onLookAround: () -> Unit,
) {
    if (Slot.Welcome in screens.slots) SlotContent(Slot.Welcome) else WelcomePlaceholder(onLookAround)
}

@Composable
private fun Region(session: SessionStore) {
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()
    RegionScreen(
        onRetry = {
            val answer = session.checkRegion()
            if (answer is AppResult.Failure) {
                if (session.isRegionBlocked.value) toasts.info(Strings.text("shell.region.still")) else toasts.error(answer.error.text())
            }
        },
        launch = { work -> scope.launch { work() } },
    )
}
