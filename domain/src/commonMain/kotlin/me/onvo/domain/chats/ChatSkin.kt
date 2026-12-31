package me.onvo.domain.chats

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.people.LocalizedWords

/**
 * Server-driven chat theme (`GET /v3/chat-themes`). Replaces the legacy 12-case enum so new
 * server themes and custom photo wallpapers work without an app update.
 */
data class ChatSkin(
    val id: String,
    val name: LocalizedWords = LocalizedWords(),
    val isPlus: Boolean = false,
    val light: Side = Side(),
    val dark: Side = Side(),
) {
    data class Picture(
        val url: String,
        val smallUrl: String? = null,
    )

    data class Side(
        val ground: String = "",
        val image: Picture? = null,
        val mine: ImmutableList<String> = persistentListOf(),
        val onMine: String = "",
        val theirs: String = "",
        val onTheirs: String = "",
        val accent: String = "",
        val quiet: String = "",
    )

    fun side(isDark: Boolean): Side = if (isDark) dark else light
}

/** Catalog returned by `GET /v3/chat-themes`. */
data class ChatSkinList(
    val items: ImmutableList<ChatSkin> = persistentListOf(),
    val photoNeedsPlus: Boolean = true,
) {
    fun byId(id: String?): ChatSkin? = id?.let { key -> items.firstOrNull { it.id == key } }
}

/** Custom photo wallpaper set for a conversation (`background` on DM state, group, or `PUT .../theme`). */
data class ChatBackground(
    val by: String? = null,
    val light: ChatSkin.Side = ChatSkin.Side(),
    val dark: ChatSkin.Side = ChatSkin.Side(),
) {
    fun side(isDark: Boolean): ChatSkin.Side = if (isDark) dark else light
}

/** Counts of tagged inbox messages from `GET dms/tags`. */
data class MessageTagCount(
    val tag: String,
    val count: Int,
    val gameTitle: String? = null,
)
