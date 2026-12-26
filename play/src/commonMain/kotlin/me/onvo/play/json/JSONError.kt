package me.onvo.play.json

import kotlinx.coroutines.CopyableThrowable
import kotlinx.coroutines.ExperimentalCoroutinesApi

/** Why text is not accepted as JSON. */
@OptIn(ExperimentalCoroutinesApi::class)
sealed class JSONError(
    message: String,
) : Exception(message),
    CopyableThrowable<JSONError> {
    class Invalid : JSONError("invalid")

    class TooDeep : JSONError("too_deep")

    class TooLarge : JSONError("too_large")

    override fun createCopy(): JSONError? = null

    override fun equals(other: Any?): Boolean = other != null && other::class == this::class

    override fun hashCode(): Int = message.hashCode()
}
