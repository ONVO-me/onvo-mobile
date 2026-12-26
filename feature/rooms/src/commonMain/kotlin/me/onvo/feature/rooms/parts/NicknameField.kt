package me.onvo.feature.rooms.parts

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import me.onvo.design.components.OnvoTextField
import me.onvo.design.text.tr
import me.onvo.domain.play.RoomNickname

/** A name for this one room, for somebody without a profile in it. It may stay empty. */
@Composable
fun NicknameField(
    text: String,
    isWrong: Boolean,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OnvoTextField(
        tr("player.entry.guestName"),
        text,
        { onChange(it.take(RoomNickname.MAX_LENGTH)) },
        modifier,
        prompt = tr("player.entry.guestNamePrompt"),
        error = if (isWrong) tr("player.error.invalid_guest_name") else null,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done),
    )
}
