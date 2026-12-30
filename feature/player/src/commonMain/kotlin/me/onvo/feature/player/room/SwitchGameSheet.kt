package me.onvo.feature.player.room

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.core.result.AppResult
import me.onvo.design.components.Card
import me.onvo.design.components.EmptyState
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SearchField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import org.koin.compose.koinInject

/** What the room plays. Its host can take everybody to another game from here. */
@Composable
internal fun SwitchGameRow(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isChoosing by remember { mutableStateOf(false) }
    val game = state.game
    Card(
        modifier = modifier.fillMaxWidth().pressable({ isChoosing = true }, shape = OnvoShape.card),
        padding = OnvoSpacing.md,
        isRaised = true,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = game?.cover,
                title = state.title,
                modifier = Modifier.size(46.dp),
                radius = OnvoRadius.md,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    tr("player.switch.title"),
                    style = OnvoTheme.type.headline,
                    color = OnvoTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    tr("player.switch.now", "game" to state.title),
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
        }
    }
    if (isChoosing) {
        SwitchGameSheet(
            state = state,
            onSwitch = { next -> onIntent(PlayerIntent.SwitchGame(next)) },
            onDismiss = { isChoosing = false },
        )
    }
}

/** The host picks the next game for the whole room. */
@Composable
private fun SwitchGameSheet(
    state: PlayerState,
    onSwitch: (Game) -> Unit,
    onDismiss: () -> Unit,
    gamesRepo: GamesRepository = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var query by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf<List<Game>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var choice by remember { mutableStateOf<Game?>(null) }
    var isSwitching by remember { mutableStateOf(false) }

    val room = state.room
    LaunchedEffect(room?.canSwitchGame) {
        if (room?.canSwitchGame != true && !isSwitching) onDismiss()
    }

    suspend fun fetch(search: String) {
        isLoading = true
        loadError = null
        val q = search.trim()
        val res = gamesRepo.games(GameQuery(text = q, mode = GameQuery.Mode.Online)).load(null)
        when (res) {
            is AppResult.Success -> loaded = res.value.items
            is AppResult.Failure -> loadError = res.error.text()
        }
        isLoading = false
    }

    LaunchedEffect(query) {
        if (query.isNotEmpty()) delay(220)
        fetch(query)
    }

    val games =
        remember(loaded, state.game?.id, room) {
            val others = loaded.filter { it.id != state.game?.id && !it.isLink && it.online }
            if (room == null) {
                others
            } else {
                others.filter { SwitchBarrier.of(it, room) == null } + others.filter { SwitchBarrier.of(it, room) != null }
            }
        }

    OnvoSheet(
        onDismiss = { if (!isSwitching) onDismiss() },
        style = SheetStyle.Tall,
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                SheetHeader(tr("player.switch.title"), subtitle = tr("player.switch.note"), onClose = { if (!isSwitching) onDismiss() })
                Column(
                    Modifier
                        .widthIn(max = OnvoSize.readable)
                        .fillMaxWidth()
                        .padding(horizontal = OnvoSpacing.page)
                        .padding(bottom = OnvoSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                ) {
                    SearchField(text = query, onTextChange = { query = it }, prompt = tr("inbox.picker.search"))
                    val err = state.control.error
                    if (err != null) {
                        InfoNote(err, icon = OnvoIcon.Alert, tone = NoteTone.Danger)
                    }
                }
                when {
                    loadError != null && games.isEmpty() -> {
                        EmptyState(
                            title = tr("inbox.picker.gamesError"),
                            message = loadError,
                            icon = OnvoIcon.Offline,
                        ) {
                            OnvoButton(tr("dm.retry"), { scope.launch { fetch(query) } }, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
                        }
                    }
                    isLoading && games.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(OnvoSpacing.xxl), contentAlignment = Alignment.Center) {
                            Spinner()
                        }
                    }
                    games.isEmpty() -> {
                        EmptyState(
                            title = tr(if (query.isEmpty()) "inbox.picker.noGames" else "inbox.picker.noMatches"),
                            icon = OnvoIcon.Games,
                        )
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 152.dp),
                            contentPadding = PaddingValues(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
                            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                            modifier = Modifier.widthIn(max = OnvoSize.readable).weight(1f),
                        ) {
                            items(games, key = { it.id }) { game ->
                                val barrier = room?.let { SwitchBarrier.of(game, it) }
                                SwitchGameTile(
                                    game = game,
                                    barrier = barrier,
                                    onClick = {
                                        if (barrier == null && !isSwitching) {
                                            haptics.select()
                                            choice = game
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = isSwitching,
                enter = fadeIn(OnvoTheme.motion.fade()),
                exit = fadeOut(OnvoTheme.motion.fade()),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Column(
                    Modifier
                        .glass(shape = OnvoShape.xxl)
                        .padding(OnvoSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                ) {
                    Spinner()
                    Text(
                        tr("player.switch.status"),
                        style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoTheme.colors.text,
                    )
                }
            }
        }
    }

    choice?.let { picked ->
        ConfirmDialog(
            title = tr("player.switch.ask", "game" to PlayerText.title(picked)),
            message = tr("player.switch.body"),
            confirmTitle = tr("player.switch.confirm"),
            onConfirm = {
                choice = null
                isSwitching = true
                onSwitch(picked)
                scope.launch {
                    delay(8_000)
                    isSwitching = false
                }
            },
            onDismiss = { choice = null },
        )
    }
}

@Composable
private fun SwitchGameTile(
    game: Game,
    barrier: SwitchBarrier?,
    onClick: () -> Unit,
) {
    val isDisabled = barrier != null
    Column(
        Modifier
            .fillMaxWidth()
            .clip(OnvoShape.card)
            .background(OnvoTheme.colors.cardRaised)
            .pressable(enabled = !isDisabled, shape = OnvoShape.card, onClick = onClick)
            .alpha(if (isDisabled) 0.52f else 1f),
    ) {
        CoverImage(
            url = game.cover,
            title = game.title,
            modifier = Modifier.fillMaxWidth(),
            radius = OnvoRadius.card,
        )
        Column(Modifier.padding(OnvoSpacing.sm), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                PlayerText.title(game),
                style = OnvoTheme.type.label,
                color = OnvoTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (barrier != null) tr(barrier.messageKey) else trPlural("studio.players.max", game.capacity),
                style = OnvoTheme.type.caption,
                color = if (barrier != null) OnvoTheme.colors.warning else OnvoTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
