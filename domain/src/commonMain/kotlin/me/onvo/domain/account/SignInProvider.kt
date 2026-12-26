package me.onvo.domain.account

/** An account somewhere else that can sign in here. [wire] is its name in the API. */
enum class SignInProvider(
    val wire: String,
    val label: String,
) {
    Google("google", "Google"),
    Apple("apple", "Apple"),
    Twitter("twitter", "X"),
    ;

    companion object {
        fun of(wire: String): SignInProvider? = entries.firstOrNull { it.wire == wire }
    }
}
