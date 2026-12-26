package me.onvo.feature.rooms.parts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.components.OnvoTextField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game

/** Opens a room for a game that is not in the Store, or an invitation, from its link. */
@Composable
fun LinkField(
    state: LinkState,
    onText: (String) -> Unit,
    onRetry: () -> Unit,
    onHost: (Game) -> Unit,
    hostTitle: String,
    modifier: Modifier = Modifier,
    /** Reads the clipboard only after this tap, because Android tells the person about it. */
    onPaste: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
) {
    val result = state.result
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        OnvoTextField(
            tr("rooms.paste.label"),
            state.text,
            onText,
            hint =
                when (result) {
                    is LinkState.Result.Found -> null
                    LinkState.Result.Checking -> tr("common.loading")
                    else -> tr("rooms.paste.hint")
                },
            error =
                when (result) {
                    LinkState.Result.Invalid -> tr("rooms.paste.invalid")
                    LinkState.Result.Solo -> tr("rooms.paste.solo")
                    LinkState.Result.Failed -> tr("player.error.service_unavailable")
                    else -> null
                },
            isLatin = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            focusRequester = focusRequester,
        )
        when {
            result == LinkState.Result.Failed ->
                OnvoButton(
                    tr("rooms.retry"),
                    onRetry,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
            onPaste != null && state.text.isEmpty() ->
                OnvoButton(tr("rooms.link.paste"), onPaste, icon = OnvoIcon.Link, kind = ButtonKind.Secondary, size = ButtonSize.Small)
        }
        val motion = OnvoTheme.motion
        AnimatedVisibility(
            result is LinkState.Result.Found,
            enter = fadeIn(motion.fade()) + expandVertically(motion.control()),
            exit = fadeOut(motion.fade()) + shrinkVertically(motion.control()),
        ) {
            val game = (result as? LinkState.Result.Found)?.game ?: return@AnimatedVisibility
            Card(isRaised = true) {
                ChoiceGameRow(game, margin = 0.dp)
                OnvoButton(hostTitle, { onHost(game) }, icon = OnvoIcon.Plus, fullWidth = true)
            }
        }
    }
}
