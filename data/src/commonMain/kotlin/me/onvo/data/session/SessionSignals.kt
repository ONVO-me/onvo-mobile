package me.onvo.data.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.domain.session.LoginEnding

/** What the HTTP client learns about the login on the way, for whoever decides what it means. */
class SessionSignals {
    private val ending = MutableStateFlow<LoginEnding?>(null)
    private val region = MutableStateFlow(false)

    /** Why the server ended the last login. */
    val ended: StateFlow<LoginEnding?> = ending.asStateFlow()

    /** The server refuses everything for the place somebody is in. */
    val isRegionBlocked: StateFlow<Boolean> = region.asStateFlow()

    fun loginEnded(why: LoginEnding?) {
        ending.value = why
    }

    fun regionBlocked(isBlocked: Boolean) {
        region.value = isBlocked
    }
}
