package me.onvo.feature.auth.system

import org.koin.core.module.Module

/** The password manager of the phone. Nothing is kept by the app itself. */
interface SavedPasswords {
    /** True when [offer] shows a question of its own. Then the autofill service must not ask too. */
    val asksItself: Boolean get() = false

    /** Asks the person which saved login to use. Null when there is none or they said no. */
    suspend fun ask(): SavedLogin?

    /** Offers to save a login that just worked. Returns at once, the question may outlive the screen. */
    fun offer(identifier: String, password: String)

    object None : SavedPasswords {
        override suspend fun ask(): SavedLogin? = null

        override fun offer(identifier: String, password: String) = Unit
    }
}

class SavedLogin(
    val identifier: String,
    val password: String,
) {
    override fun toString() = "SavedLogin"
}

interface MailApp {
    val canOpen: Boolean

    /** The inbox, where the code is. */
    fun open()

    object None : MailApp {
        override val canOpen = false

        override fun open() = Unit
    }
}

/** [SavedPasswords] and [MailApp] of this platform. */
internal expect val authSystemModule: Module
