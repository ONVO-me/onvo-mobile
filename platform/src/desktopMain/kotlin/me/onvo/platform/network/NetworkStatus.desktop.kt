package me.onvo.platform.network

import kotlinx.coroutines.flow.MutableStateFlow

actual class NetworkStatusFactory {
    /** Java cannot tell. A failed request says it. */
    actual fun create(): NetworkStatus = object : NetworkStatus {
        override val isOnline = MutableStateFlow(true)
    }
}
