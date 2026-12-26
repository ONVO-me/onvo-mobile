package me.onvo.feature.auth.signin

/** One question of the sign-in. Without any the first page shows. */
enum class SignInStep {
    Identifier,
    Password,

    // A new account, in this order.
    Username,
    Name,
    NewPassword,
    Code,

    // A forgotten password.
    Recover,
    RecoverCode,

    /** Another name than the one the server chose after Google or X. */
    Handle,
    ;

    /** Typed answers are gone with the sheet, so one careless swipe must not close these. */
    val isPrecious: Boolean get() = this == Name || this == NewPassword || this == Code || this == RecoverCode || this == Handle

    companion object {
        val registration = listOf(Username, Name, NewPassword, Code)
    }
}
