package me.onvo.feature.settings.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.Flow
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.Toast
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.rememberHaptics

/** Shows what a view model of the settings has to say. */
@Composable
fun SettingsEffects(
    effects: Flow<SettingsEffect>,
    onCloseEditor: () -> Unit = {},
) {
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val close by rememberUpdatedState(onCloseEditor)
    LaunchedEffect(effects) {
        effects.collect { effect ->
            when (effect) {
                is SettingsEffect.Say -> {
                    if (effect.tone == SettingsEffect.Tone.Failure) haptics.failure()
                    toasts.say(effect)
                }
                SettingsEffect.Saved -> haptics.success()
                SettingsEffect.CloseEditor -> close()
            }
        }
    }
}

/** For [AccountExit], whose outcome comes after its page has gone. */
@Composable
fun rememberSay(): (SettingsEffect.Say) -> Unit {
    val toasts = LocalToasts.current
    return remember(toasts) { { toasts.say(it) } }
}

private fun ToastCenter.say(effect: SettingsEffect.Say) {
    val style =
        when (effect.tone) {
            SettingsEffect.Tone.Success -> Toast.Style.Success
            SettingsEffect.Tone.Info -> Toast.Style.Info
            SettingsEffect.Tone.Failure -> Toast.Style.Error
        }
    val action = effect.undo?.let { Toast.Action(Strings.text("settings.hours.undo"), it) }
    show(Toast(effect.words.text(Strings.language.value), style = style, action = action))
}
