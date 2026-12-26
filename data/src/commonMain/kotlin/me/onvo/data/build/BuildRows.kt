package me.onvo.data.build

import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.games.gameManifest
import me.onvo.domain.build.ArchiveDeclaration
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameEdit
import me.onvo.domain.build.GameImage
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.GamePlayLink
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.GameText

internal fun JsonRow.project() = Project(
    id = text("game") ?: missing("game"),
    listing = gameManifest(),
    latest = int("latest") ?: missing("latest"),
    live = int("live"),
    updatedAt = text("updated_at") ?: missing("updated_at"),
    review = row("latest_review")?.gameReview(),
    link = row("play_link")?.gamePlayLink(),
    // Only an answer that is about the whole project has it. See ProjectShelf.
    isListingChanged = flag("draft_changed"),
    notified = int("notified"),
    pageUrl = text("page_url"),
)

internal fun JsonRow.gameReview() = GameReview(
    version = int("version") ?: missing("version"),
    decision = GameReview.Decision.of(text("decision")),
    issues = texts("issues").map(GameReview::Issue).toImmutableList(),
    reviewedAt = date("reviewed_at"),
)

internal fun JsonRow.gamePlayLink() = GamePlayLink(
    id = text("id") ?: missing("id"),
    version = int("version") ?: missing("version"),
    guests = flag("guests", or = false),
)

internal fun JsonRow.gameBuild() = GameBuild(
    game = text("game") ?: missing("game"),
    version = int("version") ?: missing("version"),
    sha256 = text("sha256") ?: missing("sha256"),
    createdAt = date("created_at"),
    manifest = gameManifest(),
    review = row("review")?.gameReview(),
)

internal fun JsonRow.gameImpact() = GameImpact(live = int("live"), players = int("players"), rooms = int("rooms"))

// What goes to the server

internal fun NewGame.body(): JsonElement = jsonBody("game" to id, *listing.fields(old = null).toTypedArray())

internal fun GameEdit.body(): JsonElement = jsonBody(
    // Refused when the project was edited somewhere else since it was read.
    "expected_update" to base.updatedAt,
    *listing.fields(old = base.listing).toTypedArray(),
    "gallery" to gallery?.map { it.body() },
)

private fun GameImage.body(): JsonElement = when (this) {
    is GameImage.Existing -> jsonBody("existing" to index)
    is GameImage.Uploaded -> jsonBody("file_id" to fileId)
}

/** Only what differs from [old], because the server keeps every field that is left out. */
private fun GameManifest.fields(old: GameManifest?): List<Pair<String, Any?>> = buildList {
    fun add(
        name: String,
        value: Any,
        before: Any?,
    ) {
        if (old == null || before != value) add(name to value)
    }
    // The texts belong together: a new main language moves them.
    val isMoved = old == null || old.defaultLocale != defaultLocale
    if (isMoved || old?.title != title) add("title" to title)
    if (isMoved || old?.description != description) add("description" to description)
    if (isMoved || old?.translations != translations) add("translations" to translations.mapValues { it.value.body() })
    if (isMoved) add("default_locale" to defaultLocale)

    add("category", category.wire, old?.category?.wire)
    add("online", online, old?.online)
    add("capacity", capacity, old?.capacity)
    add("min_players", minPlayers, old?.minPlayers)
    add("guests", guests, old?.guests)
    add("pointer_lock", pointerLock, old?.pointerLock)
    add("languages", languages.toList(), old?.languages?.toList())
    if (old?.player != player) add("player" to player.body(old?.player))
}

private fun GameText.body() = mapOf("title" to title, "description" to description)

private fun GamePlayerOptions.body(old: GamePlayerOptions?): JsonElement = jsonBody(
    "layout" to layout.wire,
    "orientation" to orientation.wire,
    "room_start" to roomStart.wire,
    // The code of the game depends on it. The server keeps it when it is left out.
    "room_data" to
        roomData
            .takeIf { it != old?.roomData.orEmpty() }
            ?.map { mapOf("name" to it.name, "write" to it.write) },
)

internal fun ArchiveDeclaration.body(): JsonObject = jsonBody(
    "files" to files.map { mapOf("path" to it.path, "bytes" to it.bytes) },
    "size" to size,
    "sha256" to sha256,
    "key_sha256" to keySha256,
)

/** `null` says that nothing is live. Leaving it out would switch the check of the server off. */
internal fun publishBody(
    version: Int,
    expecting: Int?,
    notice: String,
): JsonElement = jsonBody("version" to version, "expectedLive" to (expecting ?: JsonNull), "onUpdate" to notice)
