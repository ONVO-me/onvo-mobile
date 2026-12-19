package me.onvo.platform.push

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Reads the currently signed-in user ID at delivery/tap time so notifications intended for a
 * previous account are never routed into another user's session.
 */
class PushRecipientGate {
    private val currentUser = MutableStateFlow<(() -> String?)?>(null)

    fun bind(provider: (() -> String?)?) {
        currentUser.value = provider
    }

    fun accepts(recipientId: String): Boolean {
        val userId = currentUser.value?.invoke()
        return !userId.isNullOrBlank() && userId == recipientId
    }
}
