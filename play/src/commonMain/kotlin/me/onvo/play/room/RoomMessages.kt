package me.onvo.play.room

import me.onvo.play.contract.RoomCommand
import me.onvo.play.json.RawJSON
import me.onvo.play.network.rawJSON

/** A command as the room reads it: its type and its fields in order. A null field is left out. */
internal class RoomMessage(
    val type: String,
    vararg fields: Pair<String, RawJSON?>,
) {
    private val fields = fields.asList()

    fun text(id: String): RawJSON =
        RawJSON.objectOf(listOf("v" to RawJSON.of(1), "id" to RawJSON.of(id), "type" to RawJSON.of(type)) + fields)
}

internal fun RoomCommand.message(): RoomMessage = when (this) {
    is RoomCommand.Ready -> RoomMessage("ready", value(isOn))
    is RoomCommand.Lock -> RoomMessage("lock", value(isOn))
    is RoomCommand.Listed -> RoomMessage("listed", value(isOn))
    is RoomCommand.Approval -> RoomMessage("approval", value(isOn))
    is RoomCommand.Countries -> RoomMessage("countries", "countries" to RawJSON.arrayOf(codes.map { RawJSON.of(it) }))
    is RoomCommand.Decide -> RoomMessage("decide", "request" to RawJSON.of(request), value(approve))
    is RoomCommand.Role -> RoomMessage("role", about(member), "role" to orNull(role))
    is RoomCommand.Mute -> RoomMessage("mute", about(member), value(isOn), "medium" to medium?.let { RawJSON.of(it.wire) })
    is RoomCommand.Moderator ->
        RoomMessage(
            "moderator",
            about(member),
            value(isOn),
            "permissions" to permissions?.let { all -> RawJSON.arrayOf(all.map { RawJSON.of(it.wire) }) },
        )
    is RoomCommand.Kick -> RoomMessage("kick", about(member))
    is RoomCommand.Ban -> RoomMessage("ban", about(member))
    is RoomCommand.Unban -> RoomMessage("unban", about(member))
    is RoomCommand.Transfer -> RoomMessage("transfer", about(member))
    is RoomCommand.ChatEnabled -> RoomMessage("chatPolicy", value(isOn))
    is RoomCommand.VoiceEnabled -> RoomMessage("voicePolicy", value(isOn))
    is RoomCommand.Channels -> RoomMessage("channels", "channels" to rawJSON(channels))
    is RoomCommand.Assign -> RoomMessage("assign", about(member), "group" to orNull(group))
    is RoomCommand.SelectVoice -> RoomMessage("selectVoice", "channel" to RawJSON.of(channel.wire))
    RoomCommand.End -> RoomMessage("end")
}

private fun about(member: String) = "member" to RawJSON.of(member)

private fun value(isOn: Boolean) = "value" to RawJSON.of(isOn)

private fun orNull(text: String?): RawJSON = text?.let { RawJSON.of(it) } ?: RawJSON.Null
