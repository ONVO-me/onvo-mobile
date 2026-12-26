package me.onvo.play.network

/** Who is playing. Implemented by the app on top of its sign-in state. */
interface PlayIdentity {
    /** Stays the same while one account is signed in, across token refreshes. Null when signed out. */
    suspend fun sessionID(): String?

    suspend fun accessToken(): String?

    /** A new access token after the service refused the old one. */
    suspend fun refreshAccessToken(): String?

    /** Shown to the service only while nobody is signed in. */
    val guestPass: GuestPass
}
