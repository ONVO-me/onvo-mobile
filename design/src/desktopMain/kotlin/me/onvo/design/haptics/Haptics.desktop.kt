package me.onvo.design.haptics

import androidx.compose.runtime.Composable

private val silent = Haptics { }

@Composable
internal actual fun rememberDeviceHaptics(): Haptics = silent
