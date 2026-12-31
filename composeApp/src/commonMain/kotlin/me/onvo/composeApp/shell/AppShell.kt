package me.onvo.composeApp.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.rememberTabBarState
import me.onvo.design.glass.GlassScene
import me.onvo.design.media.ReclaimImageMemoryOnSettle
import me.onvo.design.media.TrimImageMemoryOn
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.play.PlayStage
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalPlayerOrigins
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import me.onvo.navigation.hidesTabBar

/**
 * The app once somebody is in it, as a member or a guest: five tabs, the sheets that open from
 * anywhere, and above everything the running game.
 */
@Composable
internal fun AppShell(
    router: OnvoRouter,
    screens: Screens,
    status: ShellStatus,
    modifier: Modifier = Modifier,
) {
    val place by router.place.collectAsStateWithLifecycle()
    DisposableEffect(router) {
        router.ready()
        onDispose { router.notReady() }
    }

    val isWide = usesRail()
    val barState = rememberTabBarState()
    LaunchedEffect(place.tab, place.stack.size) { barState.expand() }

    // A page with a field of its own at the lower edge takes the place of the bar, and so does the keyboard.
    // The rest of the window beside the rail holds a list and a page, but not on a phone on its side.
    val window =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize
                .toSize()
                .toDpSize()
        }
    val hasRoomForTwo = isWide && window.width - BarSize.rail >= 700.dp && window.height >= 480.dp
    LaunchedEffect(hasRoomForTwo) { router.setWide(hasRoomForTwo) }

    val isTyping = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val hasBar =
        !isWide &&
            !isTyping &&
            place.stack
                .lastOrNull()
                ?.route
                ?.hidesTabBar != true
    val systemBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The capsule grows with the text, so its real height counts once it is known.
    var capsuleHeight by remember { mutableStateOf(BarSize.capsule) }
    val capsule = if (status.capsule == null) 0.dp else capsuleHeight + OnvoSpacing.sm
    val inset = systemBar + capsule + if (isWide) 0.dp else BarSize.bar + OnvoSpacing.sm
    val measured = Modifier.capsuleHeight { capsuleHeight = it }

    val startInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
    val isPlaying = status.stage == PlayStage.FullScreen
    val origins = LocalPlayerOrigins.current
    val isOccluded = isPlaying && origins.isOpaqueFullScreen
    // Free decoded feed/store bitmaps once the full-screen game settles to maximize WebGL/GPU RAM.
    TrimImageMemoryOn(isOccluded)
    // Conservatively trim stale off-screen bitmaps + hint native GC after settling on a new tab/route.
    ReclaimImageMemoryOnSettle(place.tab to place.stack.size)
    Box(modifier.fillMaxSize()) {
        // TalkBack must not wander behind the game, and once full-screen play settles we skip
        // drawing the completely occluded GlassScene/Pages/TabBar (preserving all navigation state).
        GlassScene(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(if (isPlaying) Modifier.clearAndSetSemantics {} else Modifier)
                    .drawWithContent { if (!isOccluded) drawContent() },
            occluded = isOccluded,
        ) {
            Row(Modifier.fillMaxSize()) {
                if (isWide) ShellRail(place.tab, status, router::select)
                NoticeColumn(status.isOnline, Modifier.weight(1f).consumeWindowInsets(if (isWide) startInsets else NoInsets)) {
                    Pages(
                        place = place,
                        screens = screens,
                        onBack = router::back,
                        bottomInset = inset,
                        bareInset = systemBar + if (isWide) capsule else 0.dp,
                        modifier = if (place.tab == AppTab.Link) Modifier else Modifier.nestedScroll(barState.nestedScroll),
                    )
                }
            }
            if (isWide) {
                FloatingCapsule(
                    status,
                    measured,
                    Modifier.align(Alignment.BottomCenter).padding(start = BarSize.rail).padding(horizontal = OnvoSpacing.lg).padding(
                        bottom =
                            systemBar + OnvoSpacing.sm,
                    ),
                )
            } else {
                ShellTabBar(place.tab, status, hasBar, barState, router::select, measured, Modifier.align(Alignment.BottomCenter))
            }
            SlotContent(Slot.InviteNews)
        }
        SlotContent(Slot.Player)
    }
    SheetStack(place.sheets, screens, router::closed)
}

/** Tells the height of the capsule, and does not go below the usual one while it comes and goes. */
@Composable
private fun Modifier.capsuleHeight(onChange: (Dp) -> Unit): Modifier {
    val density = LocalDensity.current
    return onSizeChanged { size -> onChange(with(density) { size.height.toDp() }.coerceAtLeast(BarSize.capsule)) }
}

private val NoInsets = WindowInsets(0, 0, 0, 0)
