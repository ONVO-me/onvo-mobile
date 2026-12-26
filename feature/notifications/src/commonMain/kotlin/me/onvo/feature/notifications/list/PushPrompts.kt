package me.onvo.feature.notifications.list

import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import me.onvo.platform.push.PushAccess
import me.onvo.platform.push.PushPermission

/** Remembers one number on this device. */
internal interface Marker {
    fun get(): Long

    fun set(value: Long)
}

/** When to offer push notifications. Never at launch, and not again for a month after a no. */
internal class PushPrompts(
    private val permission: PushPermission,
    private val hiddenUntil: Marker,
    private val clock: Clock = Clock.System,
) {
    fun current(): PushPrompt {
        permission.refresh()
        return when {
            clock.now().toEpochMilliseconds() < hiddenUntil.get() -> PushPrompt.None
            permission.access.value == PushAccess.Askable -> PushPrompt.Ask
            permission.access.value == PushAccess.Denied -> PushPrompt.Settings
            else -> PushPrompt.None
        }
    }

    /** Somebody who just said no does not need the same card with another button. */
    suspend fun allow() {
        when (current()) {
            PushPrompt.Ask -> if (permission.request() != PushAccess.Granted) hide()
            PushPrompt.Settings -> permission.openSettings()
            PushPrompt.None -> Unit
        }
    }

    fun hide() = hiddenUntil.set((clock.now() + PAUSE).toEpochMilliseconds())

    private companion object {
        val PAUSE = 30.days
    }
}
