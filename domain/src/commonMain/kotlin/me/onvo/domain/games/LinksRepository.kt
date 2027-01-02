package me.onvo.domain.games

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/** Personal links of interactive games: listing, reading, creating, submitting and managing. */
interface LinksRepository {
    suspend fun mine(
        before: Int? = null,
        limit: Int = 25,
        matching: String? = null,
    ): AppResult<LinkInventory, AppError>

    /** Raw untouched `data` JSON object for the running game page. */
    suspend fun read(spot: PersonalLinkSpot): AppResult<String, AppError>

    /** Creates a personal link with raw JSON [body], returning the raw untouched `data` object. */
    suspend fun create(
        game: String,
        body: String,
    ): AppResult<String, AppError>

    /** Submits a contribution to [spot] with raw JSON [body], returning the raw untouched `data` object. */
    suspend fun submit(
        spot: PersonalLinkSpot,
        body: String,
    ): AppResult<String, AppError>

    /** Reads results of [spot] (owner only), returning the raw untouched `data` object. */
    suspend fun results(
        spot: PersonalLinkSpot,
        before: Int? = null,
    ): AppResult<String, AppError>

    suspend fun setPaused(
        paused: Boolean,
        link: PersonalLink,
    ): EmptyResult<AppError>

    suspend fun delete(link: PersonalLink): EmptyResult<AppError>
}
