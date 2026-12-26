package me.onvo.platform.push

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** The address of this installation for pushes: Firebase on Android, nothing on the desktop. */
interface PushTokenProvider {
    /** False in a build without Firebase keys. Then no push can arrive and nobody is asked for permission. */
    val isConfigured: Boolean

    suspend fun currentToken(): String?

    /** The current token, then every new one. */
    fun tokenStream(): Flow<String?>

    /**
     * Gives the token back, so that the last account of this device gets no more pushes here, also
     * when its server could not be told. False when that needs another attempt.
     */
    suspend fun forget(): Boolean
}

/**
 * Tapped notifications, as the flat `data` of the push. A tap can start the app, so it waits here
 * until somebody collects. It is handed out once.
 */
object PushTaps {
    private val waiting = Channel<Map<String, String>>(Channel.CONFLATED)
    val taps: Flow<Map<String, String>> = waiting.receiveAsFlow()

    fun tapped(payload: Map<String, String>) {
        waiting.trySend(payload)
    }
}

expect class PushTokenProviderFactory() {
    fun create(): PushTokenProvider
}
