package me.onvo.shared.tools.voice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** Every process of a computer may record. */
@Composable
internal actual fun rememberMicrophone(onAnswer: (MicrophoneAnswer) -> Unit): Microphone {
    val answer by rememberUpdatedState(onAnswer)
    return remember {
        object : Microphone {
            override fun ask() = answer(MicrophoneAnswer.Allowed)

            override fun openSettings() = Unit
        }
    }
}
