package me.onvo.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * Something that a link or another app left for one screen. The screen watches [value] and
 * takes it, so that it is used once.
 */
class Handover<T : Any> {
    private val current = MutableStateFlow<T?>(null)
    val value: StateFlow<T?> = current.asStateFlow()

    fun put(next: T?) {
        current.value = next
    }

    fun take(): T? = current.getAndUpdate { null }
}
