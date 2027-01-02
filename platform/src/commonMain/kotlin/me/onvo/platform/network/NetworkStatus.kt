package me.onvo.platform.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the device has a network that leads to the internet. It says nothing about ONVO's
 * servers. One for the whole app: `koinInject<NetworkStatus>()`.
 */
interface NetworkStatus {
    val isOnline: StateFlow<Boolean>

    /** True on cellular/metered or low-data-mode networks, where lighter video streams are preferred. */
    val isConstrained: StateFlow<Boolean> get() = NotConstrained
}

private val NotConstrained = MutableStateFlow(false)

expect class NetworkStatusFactory() {
    fun create(): NetworkStatus
}
