package me.onvo.play.network

import java.lang.reflect.Method

/**
 * `System.nanoTime` stops while an Android device sleeps. This module has no Android classes to
 * compile against, so the clock that does not stop is looked up once by name.
 */
private val elapsedRealtimeNanos: Method? =
    try {
        Class.forName("android.os.SystemClock").getMethod("elapsedRealtimeNanos")
    } catch (_: ReflectiveOperationException) {
        null
    }

internal actual fun sleepProofNanos(): Long = elapsedRealtimeNanos?.invoke(null) as? Long ?: System.nanoTime()
