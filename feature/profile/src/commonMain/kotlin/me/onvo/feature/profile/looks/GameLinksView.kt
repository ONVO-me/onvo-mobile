package me.onvo.feature.profile.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.core.format.OnvoFormat
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.OnvoSpinner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.LocalHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLinksState
import me.onvo.domain.games.GameLinksStore
import me.onvo.domain.games.PersonalLink
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.openLink
import me.onvo.navigation.AppLink
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.platform.share.ShareLauncher
import org.koin.compose.koinInject

/**
 * "Game links" side of the Link tab (`GameLinks.swift`):
 * Lists every personal link made from an interactive game with unseen response badges,
 * direct results launch, system sharing, pause/resume, compose post, copy link, and delete.
 */
@Composable
internal fun GameLinksView(
    store: GameLinksStore,
    modifier: Modifier = Modifier,
    play: PlayCenter = koinInject(),
    shareLauncher: ShareLauncher = koinInject(),
) {
    val state by store.state.collectAsStateWithLifecycle()
    val playStage by play.stage.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = LocalHaptics.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var deleting by remember { mutableStateOf<PersonalLink?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var sawFullScreen by remember { mutableStateOf(playStage == PlayStage.FullScreen) }

    LaunchedEffect(Unit) { store.load() }

    // A link created or answered in the player appears as soon as the player closes/minimizes.
    LaunchedEffect(playStage) {
        if (playStage == PlayStage.FullScreen) {
            sawFullScreen = true
        } else if (sawFullScreen) {
            sawFullScreen = false
            store.load()
        }
    }

    val copiedText = tr("share.copied")
    val browseInteractive = { navigator.open(AppLink.Store(category = "interactive")) }

    PullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = {
            scope.launch {
                isRefreshing = true
                try {
                    store.load()
                } finally {
                    isRefreshing = false
                }
            }
        },
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (val loaded = state.links) {
                is LoadState.Idle, is LoadState.Loading -> {
                    val existing = (loaded as? LoadState.Loading)?.previous
                    if (existing != null) {
                        gameLinksBody(
                            links = existing,
                            state = state,
                            onBrowse = browseInteractive,
                            onOpenGame = { navigator.open(Route.Game(it.id)) },
                            onOpenLink = { link ->
                                store.sawResults(link)
                                play.openLink(PersonalLinkSpot(link.game, link.id))
                            },
                            onShare = { link ->
                                scope.launch {
                                    shareLauncher.share("${link.title}\n${link.address}", title = link.title)
                                }
                            },
                            onTogglePause = { link ->
                                scope.launch {
                                    when (val res = store.setPaused(!link.paused, link)) {
                                        is AppResult.Success -> haptics?.play(Haptic.Success)
                                        is AppResult.Failure -> toasts.error(res.error.text())
                                    }
                                }
                            },
                            onCompose = { link ->
                                navigator.present(Sheet.Compose(ComposeDraft(text = link.address)))
                            },
                            onCopy = { link ->
                                clipboard.setText(AnnotatedString(link.address))
                                haptics?.play(Haptic.Success)
                                toasts.success(copiedText)
                            },
                            onDelete = { deleting = it },
                            onLoadMore = { scope.launch { store.loadMore() } },
                        )
                    } else {
                        item(key = "skeleton") {
                            GameLinksSkeleton(Modifier.widthIn(max = 560.dp).fillMaxWidth())
                        }
                    }
                }
                is LoadState.Failed -> {
                    val existing = loaded.previous
                    if (existing != null) {
                        gameLinksBody(
                            links = existing,
                            state = state,
                            onBrowse = browseInteractive,
                            onOpenGame = { navigator.open(Route.Game(it.id)) },
                            onOpenLink = { link ->
                                store.sawResults(link)
                                play.openLink(PersonalLinkSpot(link.game, link.id))
                            },
                            onShare = { link ->
                                scope.launch {
                                    shareLauncher.share("${link.title}\n${link.address}", title = link.title)
                                }
                            },
                            onTogglePause = { link ->
                                scope.launch {
                                    when (val res = store.setPaused(!link.paused, link)) {
                                        is AppResult.Success -> haptics?.play(Haptic.Success)
                                        is AppResult.Failure -> toasts.error(res.error.text())
                                    }
                                }
                            },
                            onCompose = { link ->
                                navigator.present(Sheet.Compose(ComposeDraft(text = link.address)))
                            },
                            onCopy = { link ->
                                clipboard.setText(AnnotatedString(link.address))
                                haptics?.play(Haptic.Success)
                                toasts.success(copiedText)
                            },
                            onDelete = { deleting = it },
                            onLoadMore = { scope.launch { store.loadMore() } },
                        )
                    } else {
                        item(key = "error") {
                            ErrorState(
                                error = loaded.error,
                                onRetry = { scope.launch { store.load() } },
                                message = tr("links.failed"),
                                modifier = Modifier.padding(top = OnvoSpacing.xxl),
                            )
                        }
                    }
                }
                is LoadState.Loaded -> {
                    gameLinksBody(
                        links = loaded.value,
                        state = state,
                        onBrowse = browseInteractive,
                        onOpenGame = { navigator.open(Route.Game(it.id)) },
                        onOpenLink = { link ->
                            store.sawResults(link)
                            play.openLink(PersonalLinkSpot(link.game, link.id))
                        },
                        onShare = { link ->
                            scope.launch {
                                shareLauncher.share("${link.title}\n${link.address}", title = link.title)
                            }
                        },
                        onTogglePause = { link ->
                            scope.launch {
                                when (val res = store.setPaused(!link.paused, link)) {
                                    is AppResult.Success -> haptics?.play(Haptic.Success)
                                    is AppResult.Failure -> toasts.error(res.error.text())
                                }
                            }
                        },
                        onCompose = { link ->
                            navigator.present(Sheet.Compose(ComposeDraft(text = link.address)))
                        },
                        onCopy = { link ->
                            clipboard.setText(AnnotatedString(link.address))
                            haptics?.play(Haptic.Success)
                            toasts.success(copiedText)
                        },
                        onDelete = { deleting = it },
                        onLoadMore = { scope.launch { store.loadMore() } },
                    )
                }
            }
        }
    }

    deleting?.let { link ->
        ConfirmDialog(
            title = tr("links.delete.title"),
            message = tr("links.delete.body"),
            confirmTitle = tr("links.delete"),
            onConfirm = {
                deleting = null
                scope.launch {
                    val res = store.delete(link)
                    if (res is AppResult.Failure) toasts.error(res.error.text())
                }
            },
            onDismiss = { deleting = null },
            isDestructive = true,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.gameLinksBody(
    links: List<PersonalLink>,
    state: GameLinksState,
    onBrowse: () -> Unit,
    onOpenGame: (Game) -> Unit,
    onOpenLink: (PersonalLink) -> Unit,
    onShare: (PersonalLink) -> Unit,
    onTogglePause: (PersonalLink) -> Unit,
    onCompose: (PersonalLink) -> Unit,
    onCopy: (PersonalLink) -> Unit,
    onDelete: (PersonalLink) -> Unit,
    onLoadMore: () -> Unit,
) {
    if (links.isEmpty()) {
        item(key = "empty") {
            GameLinksEmpty(
                samples = state.samples,
                onOpenGame = onOpenGame,
                onBrowse = onBrowse,
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            )
        }
        return
    }
    item(key = "new-cta") {
        OnvoButton(
            title = tr("links.new"),
            onClick = onBrowse,
            icon = OnvoIcon.Plus,
            kind = ButtonKind.Secondary,
            fullWidth = true,
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        )
    }
    items(links, key = { it.id }, contentType = { "game-link" }) { link ->
        GameLinkRow(
            link = link,
            freshCount = state.newCount(link),
            onOpen = { onOpenLink(link) },
            onShare = { onShare(link) },
            onTogglePause = { onTogglePause(link) },
            onCompose = { onCompose(link) },
            onCopy = { onCopy(link) },
            onDelete = { onDelete(link) },
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        )
    }
    if (state.next != null) {
        item(key = "more") {
            LaunchedEffect(state.next) { onLoadMore() }
            Box(Modifier.fillMaxWidth().padding(OnvoSpacing.md), contentAlignment = Alignment.Center) {
                OnvoSpinner()
            }
        }
    }
}

@Composable
private fun GameLinksEmpty(
    samples: List<Game>,
    onOpenGame: (Game) -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
    ) {
        // 3-card fanned hero: real interactive games from Store if available, otherwise decorative sample cards.
        Row(
            modifier = Modifier.padding(top = OnvoSpacing.xxl, bottom = OnvoSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy((-8).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (samples.isEmpty()) {
                SampleLinkCard(
                    icon = OnvoIcon.Help,
                    wordsKey = "links.action.quiz",
                    ground = colors.action,
                    ink = colors.onAction,
                    turn = -8f,
                )
                SampleLinkCard(
                    icon = OnvoIcon.Trophy,
                    wordsKey = "links.action.challenge",
                    ground = colors.text,
                    ink = colors.canvas,
                    turn = 0f,
                    modifier = Modifier.zIndex(1f).offset(y = (-12).dp),
                )
                SampleLinkCard(
                    icon = OnvoIcon.Calendar,
                    wordsKey = "links.action.event",
                    ground = colors.fill,
                    ink = colors.text,
                    turn = 8f,
                )
            } else {
                val shown = samples.take(3)
                shown.forEachIndexed { index, game ->
                    val middle = shown.size == 3 && index == 1
                    val turn =
                        when (shown.size) {
                            1 -> 0f
                            2 -> (index - 0.5f) * 8f
                            else -> (index - 1) * 8f
                        }
                    PosterLinkCard(
                        game = game,
                        onClick = { onOpenGame(game) },
                        modifier =
                            Modifier
                                .zIndex(if (middle) 1f else 0f)
                                .offset(y = if (middle) (-12).dp else 0.dp)
                                .rotate(turn),
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            Text(
                text = tr("links.empty.title"),
                style = OnvoTheme.type.title,
                color = colors.text,
                textAlign = TextAlign.Center,
            )
            Text(
                text = tr("links.empty.body"),
                style = OnvoTheme.type.callout,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }

        val cardShape = RoundedCornerShape(OnvoRadius.xxl)
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(colors.card, cardShape)
                    .border(0.5.dp, colors.hairline, cardShape)
                    .padding(OnvoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            HowToStep(1, tr("links.how.pick"))
            HowToStep(2, tr("links.how.make"))
            HowToStep(3, tr("links.how.share"))
        }

        OnvoButton(
            title = tr("links.new"),
            onClick = onBrowse,
            icon = OnvoIcon.Plus,
            kind = ButtonKind.Primary,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }
}

@Composable
private fun SampleLinkCard(
    icon: OnvoIcon,
    wordsKey: String,
    ground: Color,
    ink: Color,
    turn: Float,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(OnvoRadius.xxl)
    Column(
        modifier =
            modifier
                .rotate(turn)
                .size(width = 112.dp, height = 156.dp)
                .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f))
                .background(ground, shape)
                .border(0.5.dp, OnvoTheme.colors.hairline, shape)
                .padding(OnvoSpacing.md),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            Modifier.size(46.dp).background(ink.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, size = 24.dp, tint = ink)
        }
        Text(
            text = tr(wordsKey),
            style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PosterLinkCard(
    game: Game,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(OnvoRadius.xxl)
    Box(
        modifier =
            modifier
                .size(width = 112.dp, height = 156.dp)
                .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f))
                .pressable(onClick, shape = shape, label = game.title)
                .clip(shape)
                .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        RemoteImage(
            url = game.cover,
            label = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            placeholder = ImagePlaceholder.Tone(game.title),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.78f),
                    ),
                ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = game.title,
                style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = tr("links.action.${game.linkAction.wire}"),
                style = OnvoTheme.type.caption,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HowToStep(
    number: Int,
    text: String,
) {
    val colors = OnvoTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).background(colors.action, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onAction,
            )
        }
        Text(
            text = text,
            style = OnvoTheme.type.callout,
            color = colors.text,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun GameLinkRow(
    link: PersonalLink,
    freshCount: Int,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onTogglePause: () -> Unit,
    onCompose: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val cardShape = RoundedCornerShape(OnvoRadius.xxl)
    var showMenu by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .alpha(if (link.paused) 0.86f else 1f)
                .background(colors.card, cardShape)
                .border(0.5.dp, colors.hairline, cardShape)
                .padding(OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(if (link.available) Modifier.pressable(onOpen, shape = RoundedCornerShape(OnvoRadius.md)) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = link.image,
                title = link.gameTitle ?: link.title,
                modifier = Modifier.width(96.dp),
                radius = OnvoRadius.md,
            )
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = link.title,
                    style = OnvoTheme.type.headline,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                link.gameTitle?.takeIf { it.isNotBlank() }?.let { game ->
                    Text(
                        text = game,
                        style = OnvoTheme.type.meta,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val metaColor = if (link.available) colors.textSecondary else colors.danger
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = OnvoFormat.compact(link.count),
                        style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                        color = metaColor,
                    )
                    Text(
                        text = tr("links.responses"),
                        style = OnvoTheme.type.meta,
                        color = metaColor,
                    )
                    if (freshCount > 0) {
                        Text(
                            text = "+" + OnvoFormat.compact(freshCount),
                            style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onAction,
                            modifier =
                                Modifier
                                    .background(colors.action, OnvoShape.pill)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    if (link.paused || !link.available) {
                        Text("·", style = OnvoTheme.type.meta, color = metaColor)
                        Text(
                            text = tr(if (link.available) "links.paused" else "links.unavailable"),
                            style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                            color = metaColor,
                        )
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OnvoButton(
                title = tr("links.results"),
                onClick = onOpen,
                icon = OnvoIcon.Eye,
                kind = ButtonKind.Inverse,
                size = ButtonSize.Small,
                fullWidth = true,
                enabled = link.available,
                modifier = Modifier.weight(1f),
            )
            OnvoButton(
                title = tr("inbox.link.share"),
                onClick = onShare,
                icon = OnvoIcon.Share,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Small,
                fullWidth = true,
                enabled = link.available,
                modifier = Modifier.weight(1f),
            )
            Box {
                Box(
                    Modifier
                        .size(width = 40.dp, height = 36.dp)
                        .pressable({ showMenu = true }, shape = OnvoShape.pill, label = tr("share.more"))
                        .background(colors.fill, OnvoShape.pill),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OnvoIcon.More, null, size = 20.dp, tint = colors.text)
                }
                OnvoMenu(
                    isOpen = showMenu,
                    onDismiss = { showMenu = false },
                    items =
                        listOf(
                            MenuEntry(
                                title = tr(if (link.paused) "links.resume" else "links.pause"),
                                icon = if (link.paused) OnvoIcon.Play else OnvoIcon.Pause,
                            ) { onTogglePause() },
                            MenuEntry(
                                title = tr("compose.title"),
                                icon = OnvoIcon.Pencil,
                            ) { onCompose() },
                            MenuEntry(
                                title = tr("studio.link.copy"),
                                icon = OnvoIcon.Copy,
                            ) { onCopy() },
                            MenuEntry(
                                title = tr("links.delete"),
                                icon = OnvoIcon.Trash,
                                isDestructive = true,
                                startsSection = true,
                            ) { onDelete() },
                        ),
                )
            }
        }
    }
}

@Composable
private fun GameLinksSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.skeleton(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        repeat(3) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(OnvoTheme.colors.card, RoundedCornerShape(OnvoRadius.xxl))
                    .padding(OnvoSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBox(Modifier.size(width = 96.dp, height = 54.dp), radius = OnvoRadius.md)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SkeletonLine(width = 160.dp, height = 16.dp)
                        SkeletonLine(width = 100.dp, height = 12.dp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                SkeletonBox(Modifier.fillMaxWidth().height(36.dp), radius = 18.dp)
            }
        }
    }
}
