package me.onvo.data.games

import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.people.affiliation
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameComment
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameMode
import me.onvo.domain.games.GamePackage
import me.onvo.domain.games.GamePin
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShare
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.GameText
import me.onvo.domain.games.LinkAction
import me.onvo.domain.games.PersonalLink
import me.onvo.domain.games.ReleaseNotice

/** A Store card, a game page, or the page behind a private link. */
fun JsonRow.game(): Game = Game(
    id = string("game") ?: missing("game"),
    version = int("version") ?: missing("version"),
    sha256 = string("sha256").orEmpty(),
    manifest = gameManifest(),
    createdAt = date("created_at"),
    publishedAt = date("published_at"),
    pageUrl = text("page_url"),
    creator = string("creator") ?: missing("creator"),
    creatorProfile = row("creator_profile")?.gameCreator() ?: missing("creator_profile"),
    pinned = flag("pinned", or = false),
    pinNote = text("pin_note"),
    saved = flag("saved"),
    plays = int("plays"),
    ratingAverage = double("rating_average"),
    ratingCount = int("rating_count") ?: 0,
    ratingDistribution = numbers("rating_distribution")?.toImmutableList(),
    replyCount = int("reply_count") ?: 0,
    publicRooms = int("public_rooms"),
    playersOnline = int("players_online"),
    storeStatus = text("store_status"),
)

fun JsonRow.gameCreator(): GameCreator = GameCreator(
    id = id("id") ?: missing("id"),
    displayName = text("display_name"),
    avatarUrl = text("avatar_url"),
    isVerified = flag("is_verified", or = false),
    membershipBadge = text("membership_badge"),
    creatorBadge = text("creator_badge"),
    badges = texts("badges").toImmutableList(),
    isBusiness = text("account_type") == "business",
    affiliation = row("affiliation")?.let { try { it.affiliation() } catch (_: IllegalArgumentException) { null } },
)

fun JsonRow.gamePin(): GamePin = GamePin(
    game = text("game") ?: missing("game"),
    note = text("note"),
)

/** The listing fields, which stand flat in cards, drafts and builds. */
fun JsonRow.gameManifest(): GameManifest {
    val online = flag("online") ?: missing("online")
    val mode = string("mode")?.let(GameMode::of) ?: if (online) GameMode.Online else GameMode.Offline
    return GameManifest(
        title = string("title") ?: missing("title"),
        description = string("description").orEmpty(),
        category = GameCategory.of(string("category")) ?: GameCategory.Other,
        online = online,
        mode = mode,
        linkAction = LinkAction.of(string("link_action")),
        capacity = int("capacity") ?: missing("capacity"),
        minPlayers = int("min_players") ?: 1,
        guests = flag("guests", or = false),
        pointerLock = flag("pointer_lock", or = false),
        player = row("player")?.gamePlayerOptions() ?: GamePlayerOptions(),
        images = texts("images").toImmutableList(),
        // The server leaves it out for English.
        defaultLocale = text("default_locale") ?: "en",
        translations = translations().toImmutableMap(),
        languages = texts("languages").toImmutableList(),
    )
}

private fun JsonRow.translations(): Map<String, GameText> {
    val table = row("translations") ?: return emptyMap()
    return buildMap {
        for (language in table.json.keys) {
            val text = table.row(language) ?: continue
            put(language, GameText(text.text("title") ?: continue, text.string("description").orEmpty()))
        }
    }
}

private fun JsonRow.gamePlayerOptions(): GamePlayerOptions = GamePlayerOptions(
    layout = GamePlayerOptions.Layout.of(string("layout")),
    orientation = GamePlayerOptions.Orientation.of(string("orientation")),
    roomStart = GamePlayerOptions.RoomStart.of(string("room_start")),
    roomData =
        list("room_data") { row ->
            GamePlayerOptions.Collection(row.string("name") ?: row.missing("name"), row.string("write") ?: row.missing("write"))
        }.toImmutableList(),
)

fun JsonRow.gameComment(): GameComment = GameComment(
    id = id("id") ?: missing("id"),
    body = string("body") ?: missing("body"),
    username = string("username") ?: missing("username"),
    displayName = text("display_name"),
    avatarUrl = text("avatar_url"),
    createdAt = date("created_at"),
    mine = flag("mine", or = false),
    isEdited = flag("edited", or = false),
    replyCount = int("reply_count") ?: 0,
    stars = int("stars")?.takeIf { it in GameLimits.stars },
    likes = int("likes") ?: 0,
    liked = flag("liked", or = false),
    membershipBadge = text("membership_badge"),
    creatorBadge = text("creator_badge"),
    badges = texts("badges").toImmutableList(),
    isBusiness = text("account_type") == "business",
    affiliation = row("affiliation")?.let { try { it.affiliation() } catch (_: IllegalArgumentException) { null } },
)

fun JsonRow.gamePackage(): GamePackage = GamePackage(
    game = string("game") ?: missing("game"),
    version = int("version") ?: missing("version"),
    sha256 = string("sha256") ?: missing("sha256"),
    manifest = gameManifest(),
    delivery = row("archive")?.gameArchive() ?: GamePackage.Delivery.Bundle(string("bundle") ?: missing("bundle")),
    creator = text("creator"),
    storeStatus = text("store_status"),
)

private fun JsonRow.gameArchive() = GamePackage.Delivery.Archive(
    url = string("url") ?: missing("url"),
    fileId = string("file_id") ?: missing("file_id"),
    size = long("size") ?: missing("size"),
    sha256 = string("sha256") ?: missing("sha256"),
    key = string("key") ?: missing("key"),
    files =
        list("files") { row ->
            GamePackage.File(row.string("path") ?: row.missing("path"), row.long("bytes") ?: row.missing("bytes"))
        }.toImmutableList(),
)

fun JsonRow.releaseNotice(): ReleaseNotice = ReleaseNotice(int("version") ?: missing("version"), long("reloadAt"))

/**
 * The game card in the `media` of a post, a story or a message. Null for every other kind of
 * media, so try it first and then the general view.
 */
fun JsonRow.gameRef(): GameRef? {
    if (string("type") != "game") return null
    val id = string("id") ?: return null
    val meta = row("meta") ?: return null
    return GameRef(
        id = id,
        kind = GameShareKind.of(meta.string("kind")),
        version = meta.int("version"),
        room = meta.text("room_id"),
        shot = meta.int("shot") ?: 0,
        title = text("title"),
        image = text("image"),
        creator = text("subtitle"),
        link = meta.text("instance_id")?.takeIf(PersonalLink::isId),
    )
}

/** The `media` of a post, a story or a message that carries a game. */
fun GameShare.json(): JsonObject = jsonBody(
    "type" to "game",
    "id" to id,
    "kind" to kind.wire,
    "room_id" to room,
    "shot" to shot,
    "instance_id" to link,
)

private fun JsonRow.numbers(key: String): List<Int>? {
    val list = json[key] as? kotlinx.serialization.json.JsonArray ?: return null
    val numbers = list.map { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() ?: return null }
    return numbers.takeIf { it.size == GameLimits.stars.last }
}
