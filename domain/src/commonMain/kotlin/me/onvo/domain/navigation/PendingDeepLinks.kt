package me.onvo.domain.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the latest pending deep link from a push tap or incoming URL until the
 * app shell consumes it.
 */
class PendingDeepLinks {
    private val _pending = MutableStateFlow<DeepLink?>(null)
    val pending: StateFlow<DeepLink?> = _pending.asStateFlow()

    fun offer(link: DeepLink) {
        _pending.value = link
    }

    fun consume() {
        _pending.value = null
    }
}
