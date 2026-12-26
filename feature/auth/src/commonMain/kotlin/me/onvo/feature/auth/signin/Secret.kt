package me.onvo.feature.auth.signin

import kotlin.jvm.JvmInline

/** A password or code while it is typed. It cannot end up in a log by accident. */
@JvmInline
value class Secret(val text: String = "") {
    override fun toString() = "***"
}
