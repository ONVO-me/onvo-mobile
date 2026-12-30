package me.onvo.feature.games.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.components.OnvoTextField
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GamesRepository
import org.koin.compose.koinInject

/** Sends private feedback about a game directly to its creator (`POST games/{id}/feedback`). */
@OptIn(ExperimentalUuidApi::class)
@Composable
fun FeedbackSheetRoot(
    gameId: String,
    onDismiss: () -> Unit,
    gamesRepo: GamesRepository = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val toasts = LocalToasts.current
    val clientId = remember(gameId) { Uuid.random().toString() }
    var text by remember(gameId) { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    val trimmed = text.trim()

    OnvoSheet(onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            SheetHeader(tr("feedback.title"), onClose = onDismiss)
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page)
                    .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                val creatorName =
                    remember(gameId) {
                        val game = gamesRepo.peek(gameId)
                        game?.creatorProfile?.displayName?.ifBlank { null } ?: game?.creator?.ifBlank { null } ?: "Creator"
                    }
                Text(
                    tr("feedback.text", "name" to creatorName),
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                )
                OnvoTextField(
                    label = tr("feedback.title"),
                    text = text,
                    onTextChange = { text = it },
                    prompt = tr("feedback.prompt"),
                    error = problem,
                    limit = 1000,
                    minLines = 3,
                    maxLines = 6,
                )
                OnvoButton(
                    title = tr("dm.send"),
                    onClick = {
                        if (isBusy || trimmed.isEmpty()) return@OnvoButton
                        isBusy = true
                        problem = null
                        scope.launch {
                            try {
                                when (val res = gamesRepo.sendFeedback(gameId, trimmed, clientId)) {
                                    is AppResult.Success -> {
                                        toasts.success(Strings.text("feedback.sent", "name" to creatorName))
                                        onDismiss()
                                    }
                                    is AppResult.Failure -> problem = res.error.text()
                                }
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                    size = ButtonSize.Large,
                    fullWidth = true,
                    isLoading = isBusy,
                    enabled = trimmed.isNotEmpty(),
                )
            }
        }
    }
}
