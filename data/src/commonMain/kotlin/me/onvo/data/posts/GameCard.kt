package me.onvo.data.posts

import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShare
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.PersonalLink

/** The game card in the `media` of a post or a story. Null for everything else. */
internal fun JsonRow.gameCard(): GameRef? {
    val id = id("id")?.takeIf { string("type") == "game" && GameID.isValid(it) } ?: return null
    val meta = row("meta")
    return GameRef(
        id = id,
        kind = GameShareKind.of(meta?.text("kind")),
        version = meta?.int("version"),
        room = meta?.text("room_id"),
        shot = meta?.int("shot") ?: 0,
        title = text("title"),
        image = text("image"),
        creator = text("subtitle"),
        link = meta?.text("instance_id")?.takeIf(PersonalLink::isId),
    )
}

/** The `media` of a request that shares a game. The server looks the rest up itself. */
internal fun GameShare.body(): JsonObject =
    jsonBody("type" to "game", "id" to id, "kind" to kind.wire, "room_id" to room, "shot" to shot, "instance_id" to link)
