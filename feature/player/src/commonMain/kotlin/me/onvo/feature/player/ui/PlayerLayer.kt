package me.onvo.feature.player.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.SystemBack
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.play.PlayStage
import me.onvo.feature.player.controls.BarPull
import me.onvo.feature.player.controls.PlayerControls
import me.onvo.feature.player.controls.WithTextUpTo
import me.onvo.feature.player.controls.placedIn
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.host.GameHostView
import me.onvo.feature.player.launch.PlayerFailureScreen
import me.onvo.feature.player.launch.PlayerLaunchScreen
import me.onvo.feature.player.notices.FloatingChat
import me.onvo.feature.player.notices.PlayerAnnouncer
import me.onvo.feature.player.notices.PlayerBannerView
import me.onvo.feature.player.session.GameRun
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.sheet.PlayerPanels
import me.onvo.navigation.LocalPlayerOrigins
import me.onvo.play.contract.GameViewport
import me.onvo.play.contract.PlayGame

/** Draws the page of the game. Pictures put a still in its place. */
internal typealias GameView = @Composable (GameHost?, Modifier) -> Unit

private val realGame: GameView = { host, modifier -> if (host != null) GameHostView(host, modifier) }

/**
 * The running game above the whole app, and nothing at all without one. It always looks dark, like
 * most games.
 *
 * @param state null when no game is open.
 */
@Composable
internal fun PlayerLayer(
    state: PlayerState?,
    onIntent: (PlayerIntent) -> Unit,
    toasts: ToastCenter = remember { ToastCenter() },
    game: GameView = realGame,
) {
    // Stays until the closing animation is over, longer than the game itself.
    var last by remember { mutableStateOf<PlayerState?>(null) }
    SideEffect { if (state != null) last = state }
    val shown = state ?: last ?: return
    OnvoTheme(isDark = true, language = LocalLanguage.current) {
        PlayerStage(shown, state?.stage ?: PlayStage.None, onIntent, toasts, game, onGone = { last = null })
    }
}

@Composable
private fun PlayerStage(
    state: PlayerState,
    stage: PlayStage,
    onIntent: (PlayerIntent) -> Unit,
    toasts: ToastCenter,
    game: GameView,
    onGone: () -> Unit,
) {
    val origins = LocalPlayerOrigins.current
    val motion = remember { PlayerMotion(origins) }
    val direction = LocalLayoutDirection.current
    val isMirrored = direction == LayoutDirection.Rtl
    val density = LocalDensity.current
    val springs = OnvoTheme.motion
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val isFullScreen = stage == PlayStage.FullScreen
    val isPlaying = isFullScreen && !motion.isParked
    val isSettledFullScreen by remember(motion) { derivedStateOf { !motion.isParked && motion.shown <= 0.001f } }
    val showCover by remember(motion) { derivedStateOf { motion.shown > 0.5f } }

    LaunchedEffect(origins, isFullScreen, isSettledFullScreen) {
        origins.isOpaqueFullScreen = isFullScreen && isSettledFullScreen
    }
    DisposableEffect(origins) {
        onDispose { origins.isOpaqueFullScreen = false }
    }

    SystemBack(isFullScreen && state.panel == null, onProgress = {}, onCancel = {}) { onIntent(PlayerIntent.Back) }

    // Places here are physical. What is inside gets the direction of the language back.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            val geometry = rememberGeometry(Size(maxWidth.value, maxHeight.value), state)
            LaunchedEffect(state.key, stage) {
                val isGone =
                    motion.follow(
                        state.key,
                        state.game?.id,
                        stage,
                        isStarted = state.session.phase == PlayPhase.Running,
                        screen,
                        isMirrored,
                        density,
                        springs.layout(),
                    )
                if (isGone) onGone()
            }
            LaunchedEffect(stage, state.key) { if (isFullScreen) onIntent(PlayerIntent.Wake) }
            val viewport = geometry.viewport(state.chrome.isCollapsed)
            LaunchedEffect(viewport, state.isRunning, state.key) {
                onIntent(PlayerIntent.Viewport(viewport.toContract()))
            }

            if (!motion.isParked) {
                if (!isSettledFullScreen) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 1 - motion.shown }
                            .background(Color.Black)
                            // The app behind the game hears nothing of the touches on it.
                            .pointerInput(Unit) {},
                    )
                }
                key(state.key) {
                    val stageModifier =
                        if (isSettledFullScreen) {
                            Modifier.fillMaxSize().background(Color.Black)
                        } else {
                            Modifier.fillMaxSize().morphing(motion, springs.isReduced).background(Color.Black)
                        }
                    Box(stageModifier) {
                        val label = tr("player.a11y.game", "game" to state.title)
                        game(state.session.host, Modifier.placedIn(geometry.game).semantics { contentDescription = label })
                        CompositionLocalProvider(LocalLayoutDirection provides direction) { Curtain(state, geometry, onIntent) }
                        // Unmount the full-screen cover layer once the morph crosses 0.5f so no extra
                        // full-screen texture or GraphicsLayer sits over active gameplay.
                        if (showCover) {
                            RemoteImage(
                                state.game?.cover,
                                null,
                                Modifier.fillMaxSize().graphicsLayer { alpha = ((motion.shown - 0.5f) * 2).coerceIn(0f, 1f) },
                            )
                        }
                    }
                }
            }
            OnvoSheetHost(toasts = toasts) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    if (isPlaying && state.isRunning) {
                        val pull =
                            remember(motion, geometry.size.height, screen, isMirrored, density, haptics, onIntent, scope, springs) {
                                BarPull(
                                    onDrag = { motion.dragged(it, geometry.size.height, screen, isMirrored, density) },
                                    onEnd = { distance, predicted ->
                                        if (DismissDrag.minimizes(distance, predicted)) {
                                            haptics.tap()
                                            onIntent(PlayerIntent.Minimize)
                                        } else {
                                            scope.launch { motion.release(springs.control()) }
                                        }
                                    },
                                )
                            }
                        // The controls disappear before the picture shrinks. Avoid holding an
                        // extra full-screen Compose RenderNode over settled WebGL gameplay.
                        val controlsModifier =
                            if (isSettledFullScreen) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier.fillMaxSize().graphicsLayer { alpha = 1 - (motion.shown * 5).coerceAtMost(1f) }
                            }
                        Box(controlsModifier) {
                            WithTextUpTo(1.3f) { AroundGame(state, geometry, pull, onIntent) }
                            PersonalLinkStage(state, geometry.safeArea.bottom, onIntent)
                        }
                    }
                    state.session.warning?.let { warning ->
                        val isArabic = LocalLanguage.current == "ar"
                        val notice = PlayerSafetyNotice(arabic = isArabic)
                        OnvoDialog(onDismiss = { onIntent(PlayerIntent.Close) }, label = notice.title) {
                            Text(notice.title, style = OnvoTheme.type.title2, modifier = Modifier.semantics { heading() })
                            Text(notice.message(warning), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
                            Row(
                                Modifier.fillMaxWidth().padding(top = OnvoSpacing.sm),
                                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                            ) {
                                OnvoButton(
                                    title = notice.back,
                                    onClick = { onIntent(PlayerIntent.Close) },
                                    modifier = Modifier.weight(1f),
                                    kind = ButtonKind.Secondary,
                                    fullWidth = true,
                                )
                                OnvoButton(
                                    title = notice.proceed,
                                    onClick = { onIntent(PlayerIntent.AcceptWarning(warning.id)) },
                                    modifier = Modifier.weight(1f),
                                    kind = ButtonKind.Primary,
                                    fullWidth = true,
                                )
                            }
                        }
                    }
                    PlayerPanels(state, geometry, isFullScreen, onIntent)
                }
            }
        }
    }
}

@Composable
private fun rememberGeometry(
    size: Size,
    state: PlayerState,
): PlayerGeometry {
    val density = LocalDensity.current
    // Bars are gone while playing, but a split screen keeps them.
    val safe = WindowInsets.displayCutout.union(WindowInsets.systemBars)
    val layout =
        PlayerGeometry.Layout.entries.firstOrNull {
            it.name ==
                state.game
                    ?.player
                    ?.layout
                    ?.name
        } ?: PlayerGeometry.Layout.Immersive
    val insets =
        PlayerGeometry.Insets(
            top = safe.getTop(density) / density.density,
            left = safe.getLeft(density, LayoutDirection.Ltr) / density.density,
            bottom = safe.getBottom(density) / density.density,
            right = safe.getRight(density, LayoutDirection.Ltr) / density.density,
        )
    return remember(size, insets, layout) { PlayerGeometry(size, insets, layout) }
}

/** Covers the page until its first frame is there, so nothing flashes in between. */
@Composable
private fun Curtain(
    state: PlayerState,
    geometry: PlayerGeometry,
    onIntent: (PlayerIntent) -> Unit,
) {
    val phase = state.session.phase
    Crossfade(phase::class, animationSpec = OnvoTheme.motion.fade(), label = "phase") { kind ->
        when (kind) {
            PlayPhase.Preparing::class ->
                PlayerLaunchScreen(state, geometry, (phase as? PlayPhase.Preparing)?.progress, onIntent)
            PlayPhase.Failed::class ->
                (phase as? PlayPhase.Failed)?.let { PlayerFailureScreen(state, geometry, it.failure, onIntent) }
            else -> Unit
        }
    }
}

/** Everything of ONVO that lies on the running game. */
@Composable
private fun AroundGame(
    state: PlayerState,
    geometry: PlayerGeometry,
    pull: BarPull,
    onIntent: (PlayerIntent) -> Unit,
) {
    val isScreenReaderOn = rememberScreenReader()
    // Assistive technologies need the controls to stay where and how they are.
    val isQuiet = state.chrome.isFaded && state.panel == null && !isScreenReaderOn
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize()) {
            if (state.isOnline && state.chrome.showsFloatingChat && state.panel == null && state.room != null) {
                val place = geometry.floatingChat
                Box(Modifier.placedIn(place), if (direction == LayoutDirection.Rtl) Alignment.BottomEnd else Alignment.BottomStart) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) { FloatingChat(state, geometry, onIntent) }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PlayerControls(state, geometry, onIntent, pull, isQuiet)
            }
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PlayerBannerView(
                    state,
                    onIntent,
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = geometry.rail.dp)
                        .widthIn(max = minOf(410f, geometry.size.width * 0.86f).dp),
                )
                PlayerAnnouncer(state, rememberIs24Hour())
            }
        }
    }
}

internal fun PlayerGeometry.Viewport.toContract(): GameViewport = GameViewport(
    width = width.toDouble(),
    height = height.toDouble(),
    insets =
        GameViewport.Insets(
            top = insets.top.toDouble(),
            right = insets.right.toDouble(),
            bottom = insets.bottom.toDouble(),
            left = insets.left.toDouble(),
        ),
    layout = PlayGame.Layout.entries.first { it.name == layout.name },
    collapsed = isCollapsed,
)

// Only these two revisions of the safety notice are approved. Other locales
// use the English notice until an approved translation is available.
private class PlayerSafetyNotice(
    private val arabic: Boolean,
) {
    val title: String get() = if (arabic) "قبل اللعب" else "Before you play"
    val back: String get() = if (arabic) "رجوع" else "Go back"
    val proceed: String get() = if (arabic) "متابعة" else "Continue"

    fun message(warning: GameRun.LaunchWarning): String {
        val publisher = "\u2066@${warning.creator}\u2069"
        if (arabic) {
            val review = if (warning.unreviewed) " لم يراجعه فريق ONVO." else ""
            return "هذا الإصدار غير مدرج في متجر ONVO.$review\n\nلا تتابع إلا إذا كنت تثق بالناشر $publisher.\n\nلا تُدخل أبدًا معلوماتك الشخصية أو كلمات المرور أو بيانات بطاقتك داخل اللعبة."
        }
        val review = if (warning.unreviewed) " The ONVO team hasn’t reviewed it." else ""
        return "This version isn’t in the ONVO Store.$review\n\nOnly continue if you trust the publisher, $publisher.\n\nNever enter personal information, passwords or card details in the game."
    }
}
