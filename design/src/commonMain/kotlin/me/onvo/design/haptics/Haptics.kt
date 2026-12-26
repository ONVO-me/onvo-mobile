package me.onvo.design.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** What a touch says. */
enum class Haptic {
    /** A value moves: a tab, a slider step, a picker. */
    Select,

    /** A light tap: like, toggle, send. */
    Tap,

    /** Something heavy lands: a long press opens a menu, a card drops. */
    Thud,
    Success,
    Warning,
    Failure,
}

/** Touch feedback. It follows the system setting and does nothing on devices without a motor. */
fun interface Haptics {
    fun play(haptic: Haptic)

    fun select() = play(Haptic.Select)

    fun tap() = play(Haptic.Tap)

    fun thud() = play(Haptic.Thud)

    fun success() = play(Haptic.Success)

    fun warning() = play(Haptic.Warning)

    fun failure() = play(Haptic.Failure)
}

/** Tests put a recorder here. Null means the real device. */
val LocalHaptics = staticCompositionLocalOf<Haptics?> { null }

@Composable
fun rememberHaptics(): Haptics = LocalHaptics.current ?: rememberDeviceHaptics()

@Composable
internal expect fun rememberDeviceHaptics(): Haptics
