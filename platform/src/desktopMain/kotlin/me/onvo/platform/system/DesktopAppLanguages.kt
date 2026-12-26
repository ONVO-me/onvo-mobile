package me.onvo.platform.system

import java.util.Locale

actual fun createAppLanguages(): AppLanguages = object : AppLanguages {
    override val isSupported = false

    override fun chosen(): String? = null

    override fun choose(code: String?) = Unit

    override fun ofDevice(): List<String> = listOf(Locale.getDefault().language)
}
