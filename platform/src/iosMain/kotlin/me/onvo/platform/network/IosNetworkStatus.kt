package me.onvo.platform.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private class IosNetworkStatus : NetworkStatus {
    private val online = MutableStateFlow(true)
    override val isOnline: StateFlow<Boolean> = online.asStateFlow()
}

actual class NetworkStatusFactory {
    actual fun create(): NetworkStatus = IosNetworkStatus()
}
