package me.onvo.feature.player.room

import me.onvo.feature.player.session.PlaySession
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomSnapshot

/** What the pages about rooms ask of the running game. Refusals are thrown as `PlayError`. */
interface RoomDesk {
    val room: RoomSnapshot?
    val hasAccount: Boolean

    fun create(options: RoomOptions)

    fun join(
        id: String,
        options: RoomJoinOptions,
    )

    suspend fun rooms(): List<RoomListing>

    suspend fun info(id: String): RoomListing

    suspend fun benefits(): RoomBenefits

    suspend fun perform(command: RoomCommand)
}

internal class SessionDesk(
    private val session: PlaySession,
) : RoomDesk {
    override val room: RoomSnapshot? get() = session.room
    override val hasAccount: Boolean get() = session.state.value.hasAccount

    override fun create(options: RoomOptions) = session.createRoom(options)

    override fun join(
        id: String,
        options: RoomJoinOptions,
    ) = session.joinRoom(id, options)

    override suspend fun rooms() = session.publicRooms()

    override suspend fun info(id: String) = session.roomInfo(id)

    override suspend fun benefits() = session.benefits()

    override suspend fun perform(command: RoomCommand) = session.perform(command)
}
