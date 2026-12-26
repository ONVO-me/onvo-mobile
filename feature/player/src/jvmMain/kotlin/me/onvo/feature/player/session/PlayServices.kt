package me.onvo.feature.player.session

import me.onvo.feature.player.PlayAddresses
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.network.OkHttpDialer
import me.onvo.play.network.OkHttpTransport
import me.onvo.play.network.PlayClient
import me.onvo.play.network.PlayEnvironment

/** The play service for each build and sign-in, over the connections they all share. */
class PlayServices(
    private val addresses: PlayAddresses,
    private val account: PlayAccount,
) {
    private val environment by lazy { PlayEnvironment(OkHttpTransport(), OkHttpDialer()) }

    fun service(
        game: PlayGame,
        sessionID: String?,
    ): PlayService = PlayClient(game, addresses.api, sessionID, account, environment)
}
