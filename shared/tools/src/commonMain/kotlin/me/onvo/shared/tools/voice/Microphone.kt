package me.onvo.shared.tools.voice

import androidx.compose.runtime.Composable

internal enum class MicrophoneAnswer {
    Allowed,
    Denied,

    /** The system does not ask again. Only the settings of the phone help. */
    Blocked,
}

internal interface Microphone {
    /** Asks when it has to. The answer goes to the callback of [rememberMicrophone]. */
    fun ask()

    fun openSettings()
}

@Composable
internal expect fun rememberMicrophone(onAnswer: (MicrophoneAnswer) -> Unit): Microphone
