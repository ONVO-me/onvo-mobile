package me.onvo.feature.games.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OnvoRow
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.formatDate
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.shared.cards.game.GameWords

/** The quiet facts at the end of the page, and the space the game takes on this device. */
@Composable
internal fun GameInfoCard(
    state: GamePageState,
    game: Game,
    onRemoveDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        GroupedSection(title = tr("games.info.title")) {
            PageWords.languages(game)?.let { OnvoRow(tr("games.info.languages"), icon = OnvoIcon.Language, value = it) }
            OnvoRow(tr("games.info.players"), icon = OnvoIcon.People, value = GameWords.players(game))
            OnvoRow(
                tr("games.info.orientation"),
                icon = OnvoIcon.RotatePhone,
                value = tr(PageWords.orientationKey(game.player.orientation)),
            )
            (game.publishedAt ?: game.createdAt)?.let {
                OnvoRow(tr("games.info.updated"), icon = OnvoIcon.Calendar, value = formatDate(it))
            }
            OnvoRow(tr("games.info.version"), icon = OnvoIcon.Layers, value = "${game.version}")
            state.downloadSize?.let { DownloadRow(it, state.isRunning, onRemoveDownload) }
        }
    }
}

@Composable
private fun DownloadRow(
    size: Long,
    isRunning: Boolean,
    onRemove: () -> Unit,
) {
    var asks by rememberSaveable { mutableStateOf(false) }
    val value = OnvoFormat.bytes(size, LocalLanguage.current)
    // Nobody takes the files away from under a running game.
    if (isRunning) return OnvoRow(tr("games.info.download"), icon = OnvoIcon.Download, value = value)
    ActionRow(tr("games.info.download"), { asks = true }, icon = OnvoIcon.Download, value = value, trailing = {
        Icon(OnvoIcon.Trash, tr("games.info.download.remove"), size = 18.dp, tint = OnvoTheme.colors.textTertiary)
    })
    if (asks) {
        ConfirmDialog(
            tr("games.info.download"),
            tr("games.info.download.note"),
            tr("games.info.download.remove"),
            onConfirm = {
                asks = false
                onRemove()
            },
            onDismiss = { asks = false },
            isDestructive = true,
        )
    }
}
