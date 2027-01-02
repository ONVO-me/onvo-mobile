package me.onvo.domain.games

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.Serializable

/** One personal link that somebody made from an interactive game. */
data class PersonalLink(
    val id: String,
    val game: String,
    val title: String = "",
    val paused: Boolean = false,
    val count: Int = 0,
    val updatedAt: String = "",
    val updated: Instant? = null,
    val available: Boolean = true,
    val gameTitle: String? = null,
    val image: String? = null,
) {
    val address: String get() = address(game, id)

    companion object {
        private val ID = Regex("^[0-9a-f]{32}$")

        fun isId(text: String): Boolean = ID.matches(text)

        fun address(
            game: String,
            id: String,
            base: String = GameAddress.SITE,
        ): String = "${base.trimEnd('/')}/g/$game/i/$id"
    }
}

/** A personal link to open in the player. Null [id] means the player is about to create one. */
@Serializable
data class PersonalLinkSpot(
    val game: String,
    val id: String? = null,
)

/** One page of the signed-in member's personal game links. */
data class LinkInventory(
    val items: ImmutableList<PersonalLink> = persistentListOf(),
    val next: Int? = null,
)
