package me.onvo.feature.settings.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.cardSurface
import me.onvo.design.components.skeleton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * The frame of every page in the settings: one column, the title in the bar, and a word about the
 * connection when what is shown is only the last copy.
 */
@Composable
fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    OnvoPage(
        modifier = modifier,
        topBar = { OnvoTopBar(title, onBack = onBack, state = rememberTopBarState(scroll)) },
        bottomBar = bottomBar,
    ) { bars ->
        PullToRefresh(isRefreshing, onRefresh ?: {}, enabled = onRefresh != null, topInset = bars.calculateTopPadding()) {
            Box(Modifier.fillMaxSize().verticalScroll(scroll).padding(bars), Alignment.TopCenter) {
                Column(Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth()) {
                    OfflineBanner(text = tr("settings.home.offline"))
                    Column(
                        Modifier
                            .padding(horizontal = OnvoSpacing.page)
                            .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xxl),
                        Arrangement.spacedBy(OnvoSpacing.section),
                        content = content,
                    )
                }
            }
        }
    }
}

/** The row that a search in the settings led to, by the key of its title. */
val LocalFocusedSetting = staticCompositionLocalOf<String?> { null }

/** Scrolls to this row and lights it up once, when the search in the settings led to it. */
fun Modifier.setting(key: String): Modifier = composed {
    if (LocalFocusedSetting.current != key) return@composed Modifier
    val requester = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    val color = OnvoTheme.colors.accentSoft
    var isShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (isShown) return@LaunchedEffect
        // The page slides in first.
        delay(350)
        requester.bringIntoView()
        isShown = true
        glow.animateTo(1f, tween(250))
        delay(900)
        glow.animateTo(0f, tween(700))
    }
    Modifier.bringIntoViewRequester(requester).drawBehind { drawRect(color, alpha = glow.value) }
}

/** A placeholder in the shape of the groups that are coming. */
@Composable
fun SettingsSkeleton(vararg groups: Int = intArrayOf(4, 3)) {
    Column(Modifier.skeleton(), Arrangement.spacedBy(OnvoSpacing.section)) {
        for (rows in groups) {
            Column(Modifier.fillMaxWidth().cardSurface().padding(vertical = 6.dp)) {
                repeat(rows) { row ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = OnvoSpacing.lg),
                        Arrangement.spacedBy(OnvoSpacing.md),
                        Alignment.CenterVertically,
                    ) {
                        SkeletonCircle(size = 24.dp)
                        SkeletonLine(width = if (row % 2 == 0) 150.dp else 210.dp)
                    }
                }
            }
        }
    }
}
