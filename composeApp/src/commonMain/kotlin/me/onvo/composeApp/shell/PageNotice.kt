package me.onvo.composeApp.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.WebPresentation
import me.onvo.navigation.LocalNavigator
import me.onvo.platform.push.PushPermission
import org.koin.compose.koinInject

/** Configuration injected into the campaign page's `window.onvo` bridge. */
internal data class PageBridgeConfig(
    val language: String,
    val isDark: Boolean,
    val appVersion: String = "4.0.1",
    val viewerJson: String? = null,
)

/** Commands pushed from Kotlin into the active campaign web view. */
internal sealed interface PageBridgeCommand {
    data object NotifyShown : PageBridgeCommand

    data class ResolveNotifications(
        val callbackId: String,
        val granted: Boolean,
    ) : PageBridgeCommand
}

/** Events arriving from the campaign page or its platform web view lifecycle. */
internal sealed interface PageBridgeEvent {
    data object Loaded : PageBridgeEvent

    data object Failed : PageBridgeEvent

    data object Close : PageBridgeEvent

    data object ShowClose : PageBridgeEvent

    data object HideClose : PageBridgeEvent

    data class Open(
        val url: String,
    ) : PageBridgeEvent

    data class HapticKind(
        val kind: String,
    ) : PageBridgeEvent

    data class ContentHeight(
        val heightDp: Float,
    ) : PageBridgeEvent

    data class RequestNotifications(
        val callbackId: String,
    ) : PageBridgeEvent
}

/** Links that take the user elsewhere inside the app close the campaign automatically. */
internal object ServerPageLinks {
    fun leaves(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        if (trimmed.startsWith("onvo://")) return true
        val path =
            trimmed
                .substringAfter("://", missingDelimiterValue = trimmed)
                .substringAfter("/", missingDelimiterValue = "")
        return path.startsWith("settings") ||
            path.startsWith("plans") ||
            path.startsWith("plus") ||
            path.startsWith("home") ||
            path.startsWith("games") ||
            path.startsWith("inbox") ||
            path.startsWith("build") ||
            path.startsWith("profile")
    }
}

/** Builds the frozen `window.onvo` JS bridge injected at document start / page load. */
internal fun buildPageBridgeScript(
    config: PageBridgeConfig,
    platform: String,
    isIos: Boolean,
): String {
    val lang = JsonPrimitive(config.language).toString()
    val ver = JsonPrimitive(config.appVersion).toString()
    val plat = JsonPrimitive(platform).toString()
    val theme = JsonPrimitive(if (config.isDark) "dark" else "light").toString()
    val userExpr = config.viewerJson ?: "null"
    val dispatch =
        if (isIos) {
            """
            const post = (payload) => {
              const h = window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.onvoNotice;
              if (h) h.postMessage(payload);
            };
            """.trimIndent()
        } else {
            """
            const post = (payload) => {
              if (window.__onvoNative && window.__onvoNative.post) {
                window.__onvoNative.post(JSON.stringify(payload));
              }
            };
            """.trimIndent()
        }
    return """
        (() => {
          if (window.__onvoBootstrapped) return;
          window.__onvoBootstrapped = true;
          $dispatch
          const pending = {};
          let seq = 0;
          window.__onvoResolve = (id, granted) => {
            const fn = pending[id];
            if (fn) { delete pending[id]; fn(Boolean(granted)); }
          };
          window.__onvoShown = () => {
            try { window.dispatchEvent(new CustomEvent('onvo:shown')); } catch (_) {}
          };
          const api = Object.freeze({
            app: Object.freeze({ version: $ver, platform: $plat, language: $lang, theme: $theme }),
            user: $userExpr,
            close: () => post({ type: 'close' }),
            showClose: () => post({ type: 'showClose' }),
            hideClose: () => post({ type: 'hideClose' }),
            open: (url) => { if (typeof url === 'string' && url) post({ type: 'open', url }); },
            haptic: (kind) => post({ type: 'haptic', kind: String(kind || 'tap') }),
            notifications: () => new Promise((resolve) => {
              const id = 'n' + (++seq);
              pending[id] = resolve;
              post({ type: 'notifications', id });
            }),
          });
          Object.defineProperty(window, 'onvo', { value: api, writable: false, configurable: false });
          const reportHeight = () => {
            const h = Math.max(
              document.documentElement ? document.documentElement.scrollHeight : 0,
              document.body ? document.body.scrollHeight : 0
            );
            if (h > 0) post({ type: 'height', value: h });
          };
          if (typeof ResizeObserver !== 'undefined') {
            const ro = new ResizeObserver(reportHeight);
            if (document.documentElement) ro.observe(document.documentElement);
          }
          window.addEventListener('load', reportHeight);
        })();
    """.trimIndent()
}

/** Platform web view hosting a server campaign page with offscreen preload and JS bridge. */
@Composable
internal expect fun NoticeWebView(
    url: String,
    config: PageBridgeConfig,
    commands: SharedFlow<PageBridgeCommand>,
    onEvent: (PageBridgeEvent) -> Unit,
    modifier: Modifier = Modifier,
)

/**
 * Campaign web page with offscreen preload (12s timeout without burning `/seen`),
 * 4 presentation styles (`Modal`, `Sheet`, `Card`, `Fullscreen`), `window.onvo` JS bridge,
 * and 15s safety lock-in protection.
 */
@Composable
internal fun PageNotice(
    notice: ServerNotice.WebPage,
    viewer: Author?,
    isPlus: Boolean,
    onShown: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val language = LocalLanguage.current
    val isDark = OnvoTheme.colors.isDark
    val navigator = LocalNavigator.current
    val haptics = rememberHaptics()
    val push = koinInject<PushPermission>()
    val scope = rememberCoroutineScope()

    val viewerJson =
        remember(notice.knowsViewer, viewer, isPlus) {
            if (!notice.knowsViewer || viewer == null) {
                null
            } else {
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(viewer.id),
                        "username" to JsonPrimitive(viewer.username),
                        "name" to JsonPrimitive(viewer.name),
                        "is_plus" to JsonPrimitive(isPlus),
                    ),
                ).toString()
            }
        }
    val config = remember(language, isDark, viewerJson) { PageBridgeConfig(language, isDark, viewerJson = viewerJson) }
    val commands = remember(notice.id) { MutableSharedFlow<PageBridgeCommand>(extraBufferCapacity = 8) }

    var isLoaded by remember(notice.id) { mutableStateOf(false) }
    var isClosing by remember(notice.id) { mutableStateOf(false) }
    var isReleased by remember(notice.id) { mutableStateOf(false) }
    var contentHeightDp by remember(notice.id) { mutableFloatStateOf(0f) }
    var remaining by remember(notice.id) { mutableIntStateOf(if (notice.closesByPage) 0 else notice.closableAfter.coerceAtLeast(0)) }
    var canClose by remember(notice.id) { mutableStateOf(!notice.closesByPage && remaining == 0) }

    // 12-second preload timeout: if the page never finishes loading, skip silently without burning /seen.
    LaunchedEffect(notice.id) {
        delay(PRELOAD_TIMEOUT_MS)
        if (!isLoaded) onSkip()
    }

    // Countdown + 15-second safety release once visible.
    LaunchedEffect(notice.id, isLoaded) {
        if (!isLoaded) return@LaunchedEffect
        onShown()
        commands.tryEmit(PageBridgeCommand.NotifyShown)
        launch {
            delay(LONGEST_HOLD_MS)
            isReleased = true
            canClose = true
        }
        if (!notice.closesByPage) {
            while (remaining > 0) {
                delay(1_000)
                remaining -= 1
            }
            canClose = true
        }
    }

    val closeNow = {
        if (!isClosing) {
            isClosing = true
            onDismiss()
        }
    }

    val handleEvent: (PageBridgeEvent) -> Unit = { event ->
        when (event) {
            PageBridgeEvent.Loaded -> isLoaded = true
            PageBridgeEvent.Failed -> if (!isLoaded) onSkip() else closeNow()
            PageBridgeEvent.Close -> closeNow()
            PageBridgeEvent.ShowClose -> canClose = true
            PageBridgeEvent.HideClose -> if (!isReleased) canClose = false
            is PageBridgeEvent.Open -> {
                if (ServerPageLinks.leaves(event.url)) closeNow()
                navigator.openUrl(event.url)
            }
            is PageBridgeEvent.HapticKind ->
                haptics.play(
                    when (event.kind.lowercase()) {
                        "success" -> Haptic.Success
                        "warning" -> Haptic.Warning
                        "failure", "error" -> Haptic.Failure
                        "select" -> Haptic.Select
                        else -> Haptic.Tap
                    },
                )
            is PageBridgeEvent.ContentHeight -> if (event.heightDp > 0f) contentHeightDp = event.heightDp
            is PageBridgeEvent.RequestNotifications -> {
                scope.launch {
                    val granted = push.ask()
                    commands.tryEmit(PageBridgeCommand.ResolveNotifications(event.callbackId, granted))
                }
            }
        }
    }

    val closeControl: @Composable (Modifier, () -> Unit) -> Unit = { mod, close ->
        when {
            canClose -> IconButton(OnvoIcon.Close, tr("common.close"), close, mod, surface = IconButtonSurface.Glass)
            notice.closesByPage -> Unit
            else -> Countdown(remaining, notice.closableAfter, mod)
        }
    }

    val body: @Composable (Modifier, () -> Unit) -> Unit = { mod, close ->
        Column(mod) {
            if (notice.showsHeader) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = OnvoSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        notice.title.orEmpty(),
                        style = OnvoTheme.type.headline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    closeControl(Modifier, close)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                NoticeWebView(
                    url = notice.url,
                    config = config,
                    commands = commands,
                    onEvent = handleEvent,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!notice.showsHeader) closeControl(Modifier.align(Alignment.TopEnd).padding(OnvoSpacing.md), close)
            }
        }
    }

    // Offscreen preload stage: keep the WebView attached at 0 alpha until first frame loads.
    if (!isLoaded) {
        Box(Modifier.size(1.dp).alpha(0f)) {
            NoticeWebView(
                url = notice.url,
                config = config,
                commands = commands,
                onEvent = handleEvent,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp
        val effectivePresentation =
            if (notice.presentation == WebPresentation.Sheet && isWide) WebPresentation.Card else notice.presentation
        val screenHeight = maxHeight
        val targetHeight =
            notice.heightPercent?.let { pct -> screenHeight * (pct.coerceIn(20, 95) / 100f) }
                ?: contentHeightDp.takeIf { it > 120f }?.dp?.coerceAtMost(screenHeight * 0.88f)

        when (effectivePresentation) {
            WebPresentation.Sheet -> {
                OnvoSheet(onDismiss = closeNow, style = SheetStyle.Tall, canDismiss = canClose) {
                    val close = LocalSheetDismiss.current ?: closeNow
                    val sheetMod =
                        if (targetHeight != null) {
                            Modifier.fillMaxWidth().height(targetHeight)
                        } else {
                            Modifier.fillMaxSize()
                        }
                    body(sheetMod, close)
                }
            }
            WebPresentation.Card -> {
                ServerPageCard(canDismiss = canClose, onDismiss = closeNow) {
                    val cardMod =
                        Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .let { m -> if (targetHeight != null) m.height(targetHeight) else m.heightIn(min = 320.dp, max = screenHeight * 0.82f) }
                            .clip(RoundedCornerShape(30.dp))
                            .background(OnvoTheme.colors.sheet)
                    body(cardMod, closeNow)
                }
            }
            WebPresentation.Modal -> {
                ServerPageCard(canDismiss = canClose, onDismiss = closeNow) {
                    val modalMod =
                        Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .fillMaxHeight(0.88f)
                            .clip(RoundedCornerShape(28.dp))
                            .background(OnvoTheme.colors.sheet)
                    body(modalMod, closeNow)
                }
            }
            WebPresentation.Fullscreen -> {
                Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).safeDrawingPadding()) {
                    body(Modifier.fillMaxSize(), closeNow)
                }
            }
        }
    }
}

@Composable
private fun ServerPageCard(
    canDismiss: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f), 0.94f),
        exit = fadeOut(tween(140, easing = EaseIn)) + scaleOut(tween(140, easing = EaseIn), 0.96f),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.48f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { if (canDismiss) onDismiss() },
                ).safeDrawingPadding()
                .padding(OnvoSpacing.page),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            ) {
                content()
            }
        }
    }
}

/** The ring fills while the seconds pass. */
@Composable
private fun Countdown(
    remaining: Int,
    total: Int,
    modifier: Modifier,
) {
    Box(modifier.size(44.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
        val done = if (total > 0) (total - remaining).toFloat() / total else 1f
        Canvas(Modifier.size(34.dp)) {
            val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color.White.copy(alpha = 0.3f), style = stroke)
            drawArc(Color.White, startAngle = -90f, sweepAngle = 360f * done, useCenter = false, style = stroke)
        }
        Text(remaining.toString(), style = OnvoTheme.type.meta, color = Color.White)
    }
}

private const val PRELOAD_TIMEOUT_MS = 12_000L
private const val LONGEST_HOLD_MS = 15_000L
