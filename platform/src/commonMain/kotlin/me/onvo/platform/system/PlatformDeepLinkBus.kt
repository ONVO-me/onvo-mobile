package me.onvo.platform.system

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Cold-start-safe incoming URL bus fed by Swift (`iOSApp.swift` `.onOpenURL` /
 * `.onContinueUserActivity(NSUserActivityTypeBrowsingWeb)`) and Android (`MainActivity`).
 */
object PlatformDeepLinkBus {
    private val pending = MutableStateFlow<String?>(null)
    private val stream = Channel<String>(Channel.CONFLATED)

    val urls: Flow<String> = stream.receiveAsFlow()

    fun onIncomingUrl(url: String) {
        val cleaned = url.trim()
        if (cleaned.isEmpty()) return
        pending.value = cleaned
        stream.trySend(cleaned)
    }

    fun consumePending(): String? {
        val current = pending.value ?: return null
        pending.value = null
        return current
    }
}
