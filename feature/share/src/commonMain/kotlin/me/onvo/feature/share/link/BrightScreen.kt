package me.onvo.feature.share.link

import androidx.compose.runtime.Composable

/**
 * Turns the screen up while a code is held in front of a camera. When [isOn] ends or the sheet
 * closes, the phone goes back to the brightness of its owner.
 */
@Composable
internal expect fun BrightScreen(isOn: Boolean)
