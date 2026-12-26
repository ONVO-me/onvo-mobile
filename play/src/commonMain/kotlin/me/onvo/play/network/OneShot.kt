package me.onvo.play.network

import kotlinx.coroutines.CompletableDeferred

/**
 * One answer for whoever waits. The first [resolve] wins and later ones are ignored, so an answer
 * can race with a deadline.
 */
class OneShot<Value> {
    private val answer = CompletableDeferred<Value>()

    fun resolve(value: Value) {
        answer.complete(value)
    }

    suspend fun wait(): Value = answer.await()
}
