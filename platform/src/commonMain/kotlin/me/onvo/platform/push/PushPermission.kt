package me.onvo.platform.push

import kotlinx.coroutines.flow.StateFlow

/** Whether the system shows notifications of this app. */
enum class PushAccess {
    Unknown,

    /** The system would still ask. */
    Askable,

    /** Only the settings of the system can help. */
    Denied,
    Granted,

    /** This build or device gets no pushes, so there is nothing to ask for. */
    Unavailable,
}

/** The app asks only where the use is plain to see, never at launch. */
interface PushPermission {
    val access: StateFlow<PushAccess>

    /** Reads it again. Somebody may come back from the settings of the system. */
    fun refresh()

    /** Shows the question of the system. Returns what is true afterwards. */
    suspend fun request(): PushAccess

    /** The page of this app in the settings of the system. */
    fun openSettings()

    /**
     * Unified prompt flow: asks if undecided, opens notification settings if denied, and returns
     * whether notifications are granted afterwards.
     */
    suspend fun ask(): Boolean {
        refresh()
        return when (access.value) {
            PushAccess.Granted -> true
            PushAccess.Denied -> {
                openSettings()
                false
            }
            PushAccess.Askable, PushAccess.Unknown -> request() == PushAccess.Granted
            PushAccess.Unavailable -> false
        }
    }
}

expect class PushPermissionFactory() {
    fun create(tokens: PushTokenProvider): PushPermission
}
