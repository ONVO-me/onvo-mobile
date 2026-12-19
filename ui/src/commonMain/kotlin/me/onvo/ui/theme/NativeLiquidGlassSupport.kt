package me.onvo.ui.theme

/**
 * True on iOS 26+ where Nativra renders genuine native Liquid Glass controls;
 * false on older iOS, Android, and Desktop where ONVO's material glass fallback runs.
 */
internal expect fun usesNativeLiquidGlass(): Boolean
