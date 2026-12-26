package me.onvo.feature.player.session

import me.onvo.domain.games.Game
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.play.RoomJoinOptions
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.rooms.Room
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomJoinOptions as PlayJoinOptions
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomOptions as PlayRoomOptions

/** @param isPreview a build that is not in the Store. It runs alone, with saves of its own. */
fun Game.toPlayGame(isPreview: Boolean = false): PlayGame = PlayGame(
    id = id,
    version = version,
    sha256 = sha256.takeIf { it.isNotEmpty() },
    pageURL = pageUrl,
    title = title,
    online = online && !isPreview,
    allowsGuests = allowsGuests,
    pointerLock = manifest.pointerLock,
    layout = PlayGame.Layout.of(player.layout.wire) ?: PlayGame.Layout.Immersive,
    orientation = PlayGame.Orientation.of(player.orientation.wire) ?: PlayGame.Orientation.Any,
    roomStartsFromSolo = player.roomStart == GamePlayerOptions.RoomStart.Solo,
    isPreview = isPreview || isLink,
)

internal fun RoomOptions.toPlay(): PlayRoomOptions = PlayRoomOptions(
    anonymous = anonymous,
    guestName = guestName,
    allowGuests = allowGuests,
    allowedCountries = allowedCountries,
    name = name.takeIf { it.isNotBlank() },
    capacity = capacity,
    listed = listed,
    requiresApproval = requiresApproval,
    code = code?.takeIf { it.isNotEmpty() },
    chat = chat,
    voice = voice,
    channels = RoomChannels(direct = direct),
)

internal fun RoomJoinOptions.toPlay(): PlayJoinOptions =
    PlayJoinOptions(anonymous = anonymous, guestName = guestName, code = code?.takeIf { it.isNotEmpty() }, spectator = spectator)

internal fun Room.toListing(): RoomListing = RoomListing(
    id = id,
    name = name,
    capacity = capacity,
    occupied = occupied,
    playing = playing,
    listed = listed,
    requiresApproval = requiresApproval,
    requiresCode = requiresCode,
    locked = locked,
    allowGuests = allowGuests,
    creatorCountry = creatorCountry,
    allowedCountries = allowedCountries,
)
