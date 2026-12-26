package me.onvo.feature.share

import java.lang.reflect.Proxy

/** A part that a test does not expect to be asked. Tests delegate to it and write only what they need. */
internal inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("${T::class.simpleName}.${method.name} was not expected")
    } as T
