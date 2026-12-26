package me.onvo.domain.rooms

import kotlin.time.Instant

/**
 * A room this app opened. The service has no list of them, and one that was forgotten blocks the
 * next one until it closes by itself.
 */
data class OpenedRoom(
    val id: String,
    val game: String,
    val name: String,
    val openedAt: Instant,
)
