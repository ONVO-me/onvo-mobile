package me.onvo.platform.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.platform.AppContextHolder

actual class NetworkStatusFactory {
    actual fun create(): NetworkStatus = AndroidNetworkStatus(AppContextHolder.require())
}

/** Watches the default network for as long as the process lives. */
class AndroidNetworkStatus(
    context: Context,
) : NetworkStatus {
    private val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    override val isOnline = MutableStateFlow(manager == null || manager.hasInternet(manager.activeNetwork))
    override val isConstrained = MutableStateFlow(manager?.isActiveNetworkMetered == true)

    private val callback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                capabilities: NetworkCapabilities,
            ) {
                isOnline.value = capabilities.reachesInternet()
                isConstrained.value = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }

            override fun onLost(network: Network) {
                // A phone that moves from Wi-Fi to mobile data loses one network and has the next.
                val next = manager?.activeNetwork?.takeIf { it != network }
                isOnline.value = manager?.hasInternet(next) ?: true
                isConstrained.value =
                    next?.let { manager?.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false }
                        ?: (manager?.isActiveNetworkMetered == true)
            }
        }

    init {
        // Some devices refuse more callbacks than a fixed number. Then the app counts as online,
        // and a failed request says the rest.
        runCatching { manager?.registerDefaultNetworkCallback(callback) }.onFailure { isOnline.value = true }
    }

    private fun ConnectivityManager.hasInternet(network: Network?): Boolean =
        network != null && getNetworkCapabilities(network)?.reachesInternet() == true

    /** Not `VALIDATED`: that check fails behind some firewalls and VPNs where ONVO still works. */
    private fun NetworkCapabilities.reachesInternet() = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
