package me.onvo.platform.network

import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the device has a network that leads to the internet. It says nothing about ONVO's
 * servers. One for the whole app: `koinInject<NetworkStatus>()`.
 */
interface NetworkStatus {
    val isOnline: StateFlow<Boolean>
}

expect class NetworkStatusFactory() {
    fun create(): NetworkStatus
}
