package me.onvo.ui.theme

import platform.UIKit.UIDevice

internal actual fun usesNativeLiquidGlass(): Boolean {
    val major = UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0
    return major >= 26
}
