package me.onvo.design.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

/**
 * Gellix for Latin letters and digits, SF Arabic for Arabic letters, in one family, so that a
 * text may mix both. Where the platform cannot join them, the letters of [language] get the
 * right font and the others the one of the system.
 */
@Composable
internal expect fun rememberOnvoFamily(language: String): FontFamily
