package me.onvo.feature.extras.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.extras.music.openSafely
import me.onvo.navigation.LocalNavigator
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import org.koin.compose.koinInject

/** A page of the web on top of the app, for `Route.Browser`. */
@Composable
internal fun BrowserRoot(url: String) = Browser(url, LocalNavigator.current::back, Modifier.safeDrawingPadding())

/** The same in a sheet, for `Sheet.Page`. */
@Composable
internal fun PageSheet(url: String) = Browser(url, LocalSheetDismiss.current ?: LocalNavigator.current::dismiss)

@Composable
private fun Browser(
    url: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = remember(url) { WebPageState(url) }
    val toasts = LocalToasts.current
    val system = LocalUriHandler.current
    val clipboard = koinInject<Clipboard>()
    val share = koinInject<ShareSheet>()
    val scope = rememberCoroutineScope()
    val copied = tr("tools.web.copied")
    val refused = tr("tools.web.refused")
    val open = { address: String -> if (!system.openSafely(address)) toasts.error(refused) }
    BackInPage(state.canGoBack) { state.controls?.back() }
    BrowserScreen(
        state = state,
        onClose = onClose,
        onShare = { scope.launch { share.shareUrl(state.url) } },
        onCopy = {
            clipboard.copy(state.url)
            toasts.success(copied)
        },
        onOutside = { open(state.url) },
        modifier = modifier,
    ) { place -> WebPage(state, open, { toasts.error(refused) }, place) }
}

@Composable
internal fun BrowserScreen(
    state: WebPageState,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onOutside: () -> Unit,
    modifier: Modifier = Modifier,
    page: @Composable (Modifier) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).then(modifier)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(OnvoIcon.Close, tr("common.close"), onClose)
            Address(state, Modifier.weight(1f))
            IconButton(OnvoIcon.Share, tr("tools.web.share"), onShare, enabled = state.start != null)
            PageMenu(state, onCopy, onOutside)
        }
        LoadingLine(state)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // The web view stays below the message, so that its history is not lost.
            if (state.start != null) page(Modifier.fillMaxSize())
            state.problem?.let { Problem(it, state::retry, onOutside) }
        }
    }
}

@Composable
private fun Address(
    state: WebPageState,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val isSafe = state.problem != WebProblem.Unsafe && state.problem != WebProblem.Refused
    val spoken = tr(if (isSafe) "tools.web.safe" else "tools.web.unsafe", "host" to state.host)
    Column(
        modifier.padding(horizontal = OnvoSpacing.xs).semantics(mergeDescendants = true) {
            contentDescription =
                "${state.title} $spoken".trim()
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.title.isNotBlank()) {
            Text(
                state.title,
                style = OnvoTheme.type.label.copy(textDirection = TextDirection.Content),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // The title is what the page says about itself. The host is what is true.
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (isSafe) OnvoIcon.Lock else OnvoIcon.Alert,
                null,
                size = 13.dp,
                tint = if (isSafe) colors.textSecondary else colors.danger,
            )
            Text(
                state.host,
                style =
                    (if (state.title.isBlank()) OnvoTheme.type.label else OnvoTheme.type.caption).copy(
                        textDirection = TextDirection.Ltr,
                    ),
                color = if (state.title.isBlank()) colors.text else colors.textSecondary,
                maxLines = 1,
                // The end of a host is the part that counts.
                overflow = TextOverflow.StartEllipsis,
            )
        }
    }
}

@Composable
private fun PageMenu(
    state: WebPageState,
    onCopy: () -> Unit,
    onOutside: () -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    val controls = state.controls
    Box {
        IconButton(OnvoIcon.More, tr("tools.web.menu"), { isOpen = true })
        OnvoMenu(
            isOpen,
            { isOpen = false },
            listOf(
                MenuEntry(tr("tools.web.back"), OnvoIcon.ArrowLeft, isEnabled = state.canGoBack) { controls?.back() },
                MenuEntry(tr("tools.web.forward"), OnvoIcon.ArrowRight, isEnabled = state.canGoForward) { controls?.forward() },
                if (state.isLoading) {
                    MenuEntry(tr("tools.web.stop"), OnvoIcon.Close) { controls?.stop() }
                } else {
                    MenuEntry(tr("tools.web.reload"), OnvoIcon.Refresh, isEnabled = state.start != null) { state.retry() }
                },
                MenuEntry(tr("tools.web.copy"), OnvoIcon.Copy, startsSection = true, onClick = onCopy),
                MenuEntry(tr("tools.web.outside"), OnvoIcon.ArrowUpRight, isEnabled = state.start != null, onClick = onOutside),
            ).toImmutableList(),
        )
    }
}

@Composable
private fun LoadingLine(state: WebPageState) {
    val share by animateFloatAsState(if (state.isLoading) state.progress.coerceAtLeast(0.08f) else 1f, OnvoTheme.motion.layout())
    val alpha by animateFloatAsState(if (state.isLoading) 1f else 0f, OnvoTheme.motion.fade())
    val line = OnvoTheme.colors.hairline
    val color = OnvoTheme.colors.ring
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawRect(line, Offset(0f, size.height - 1f), Size(size.width, 1f))
        if (alpha > 0) {
            val width = size.width * share
            val start = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRect(color, Offset(start, 0f), Size(width, size.height), alpha)
        }
    }
}

@Composable
private fun Problem(
    problem: WebProblem,
    onRetry: () -> Unit,
    onOutside: () -> Unit,
) {
    val key = "tools.web." + problem.name.lowercase()
    Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas), Alignment.Center) {
        EmptyState(
            tr("$key.title"),
            art = if (problem == WebProblem.Unreachable) EmptyArt.Offline else null,
            icon = if (problem == WebProblem.Unreachable) null else OnvoIcon.Alert,
            message = tr("$key.text"),
        ) {
            when (problem) {
                WebProblem.Refused, WebProblem.Unsafe -> Unit
                WebProblem.Crashed -> OnvoButton(tr("tools.web.outside"), onOutside, kind = ButtonKind.Secondary)
                WebProblem.Unreachable -> OnvoButton(tr("common.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
            }
        }
    }
}
