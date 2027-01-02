package me.onvo.data.games

import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.flatMap
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.domain.games.LinkInventory
import me.onvo.domain.games.LinksRepository
import me.onvo.domain.games.PersonalLink
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.RawJSON

/** Personal links of interactive games (`/v3/games/.../instances/...`). */
class LinksRepositoryImpl(
    private val api: Api,
) : LinksRepository {
    override suspend fun mine(
        before: Int?,
        limit: Int,
        matching: String?,
    ): AppResult<LinkInventory, AppError> = api.get(
        "games/library/links",
        "before" to before,
        "limit" to limit,
        "q" to matching?.trim()?.ifEmpty { null },
    ) { row ->
        LinkInventory(
            items = row.list("items") { it.personalLink() }.toImmutableList(),
            next = row.int("next"),
        )
    }

    override suspend fun read(spot: PersonalLinkSpot): AppResult<String, AppError> {
        val id = spot.id ?: return AppResult.failure(AppError.Network.ClientError(404))
        return api.raw(ApiRequest.get("games/${spot.game}/instances/$id")).flatMap(::extractData)
    }

    override suspend fun create(
        game: String,
        body: String,
    ): AppResult<String, AppError> = api.raw(ApiRequest.postRaw("games/$game/instances", body)).flatMap(::extractData)

    override suspend fun submit(
        spot: PersonalLinkSpot,
        body: String,
    ): AppResult<String, AppError> {
        val id = spot.id ?: return AppResult.failure(AppError.Network.ClientError(404))
        return api.raw(ApiRequest.postRaw("games/${spot.game}/instances/$id/responses", body)).flatMap(::extractData)
    }

    override suspend fun results(
        spot: PersonalLinkSpot,
        before: Int?,
    ): AppResult<String, AppError> {
        val id = spot.id ?: return AppResult.failure(AppError.Network.ClientError(404))
        val req = ApiRequest.get("games/${spot.game}/instances/$id/responses", "before" to before, "limit" to 20)
        return api.raw(req).flatMap(::extractData)
    }

    override suspend fun setPaused(
        paused: Boolean,
        link: PersonalLink,
    ): EmptyResult<AppError> = api.patch("games/${link.game}/instances/${link.id}", jsonBody("paused" to paused))

    override suspend fun delete(link: PersonalLink): EmptyResult<AppError> = api.delete("games/${link.game}/instances/${link.id}")

    private fun extractData(raw: String): AppResult<String, AppError> = try {
        val envelope = RawJSON.validating(raw)
        val data = JSONSlices(envelope)["data"]
        if (data != null) AppResult.success(data.text) else AppResult.failure(AppError.Network.Serialization())
    } catch (problem: Exception) {
        AppResult.failure(AppError.Network.Serialization(problem))
    }
}

internal fun JsonRow.personalLink(): PersonalLink = PersonalLink(
    id = text("id") ?: missing("id"),
    game = text("game") ?: missing("game"),
    title = string("title").orEmpty(),
    paused = flag("paused", or = false),
    count = int("count") ?: 0,
    updatedAt = string("updated_at").orEmpty(),
    updated = date("updated_at"),
    available = flag("available", or = true),
    gameTitle = text("game_title"),
    image = text("image"),
)
