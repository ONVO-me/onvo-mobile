@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.platform.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_constrained
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.darwin.DISPATCH_QUEUE_PRIORITY_LOW
import platform.darwin.dispatch_get_global_queue

private class IosNetworkStatus : NetworkStatus {
    private val online = MutableStateFlow(true)
    override val isOnline: StateFlow<Boolean> = online.asStateFlow()
    private val constrained = MutableStateFlow(false)
    override val isConstrained: StateFlow<Boolean> = constrained.asStateFlow()

    private val monitor = nw_path_monitor_create()

    init {
        nw_path_monitor_set_update_handler(monitor) { path ->
            val satisfied = path != null && nw_path_get_status(path) == nw_path_status_satisfied
            online.value = satisfied
            constrained.value = path != null && (nw_path_is_expensive(path) || nw_path_is_constrained(path))
        }
        nw_path_monitor_set_queue(monitor, dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_LOW.toLong(), 0u))
        nw_path_monitor_start(monitor)
    }
}

actual class NetworkStatusFactory {
    actual fun create(): NetworkStatus = IosNetworkStatus()
}
