package me.onvo.platform.system

/**
 * The language that the system keeps for this app: Settings, Apps, ONVO, Language (Android 13 and
 * newer). Older systems know only one language for everything.
 */
interface AppLanguages {
    /** False where the system has no such setting. The other functions do nothing then. */
    val isSupported: Boolean

    /** The code of the chosen language. Null while the app follows the system. */
    fun chosen(): String?

    /** Null follows the system again. */
    fun choose(code: String?)

    /** The languages of the device in the order of the person, such as "ar", "en". */
    fun ofDevice(): List<String>
}

expect fun createAppLanguages(): AppLanguages
