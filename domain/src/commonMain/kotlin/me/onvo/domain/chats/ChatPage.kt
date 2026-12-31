package me.onvo.domain.chats

import kotlinx.collections.immutable.ImmutableList

/** Messages of a chat, newest first, as the server sends them. */
data class ChatPage(
    val items: ImmutableList<ChatMessage>,
    val cursor: String?,
    val hasMore: Boolean,
    /** Changes when a message is edited, unsent or gets a reaction. Null on older pages of a direct chat. */
    val revision: String?,
    /** Direct chats, and only on the newest page. */
    val direct: DirectChatState? = null,
    /** Groups only. */
    val group: ChatGroup? = null,
    /** Photo attachment permission on the newest page (`open`, `plus`, `closed`, or null on older servers). */
    val images: ImageAccess? = null,
    /** Remaining rolling 24h free photo quota (`null` for Plus or older servers). */
    val quota: ImageQuota? = null,
)

/** What the server says about a direct chat beside its messages. */
data class DirectChatState(
    val muted: Boolean,
    /** Null when the viewer may write. */
    val restriction: ChatRestriction?,
    /** The account is gone or suspended. */
    val peerUnavailable: Boolean,
    val theme: String? = null,
    val background: ChatBackground? = null,
    /** True when a non-followed account wrote and the viewer hasn't accepted the request yet. */
    val isRequest: Boolean = false,
)
