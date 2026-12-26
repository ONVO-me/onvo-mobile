package me.onvo.play.network

/** The real network and the real time, for every [PlayClient] of the app. */
fun PlayEnvironment.Companion.live(): PlayEnvironment = PlayEnvironment(OkHttpTransport(), OkHttpDialer(PlayHTTP.client))
