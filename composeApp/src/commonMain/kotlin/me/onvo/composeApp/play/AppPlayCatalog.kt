package me.onvo.composeApp.play

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.games.gamePackage
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GamePackage
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomProblem
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.feature.player.session.PlayCatalog
import me.onvo.play.contract.ReleaseNotice

/** The games and rooms of the app, as the player asks for them. */
internal class AppPlayCatalog(
    private val games: GamesRepository,
    private val rooms: RoomsRepository,
    private val api: Api,
) : PlayCatalog {
    override fun known(gameId: String): Game? = games.peek(gameId)

    override suspend fun card(
        gameId: String,
        fresh: Boolean,
    ): AppResult<Game, AppError> = (if (fresh) null else games.peek(gameId))?.let { AppResult.success(it) } ?: games.load(gameId)

    /** The newest build may differ from the release in everything, so its card comes from its own files. */
    override suspend fun preview(
        gameId: String,
        version: Int,
    ): AppResult<Game, AppError> = files(gameId, version).map { build ->
        val published = games.peek(gameId)
        Game(
            id = build.game,
            version = build.version,
            sha256 = build.sha256,
            manifest = build.manifest,
            creator = build.creator ?: published?.creator.orEmpty(),
            creatorProfile = published?.creatorProfile ?: GameCreator(id = ""),
            storeStatus = build.storeStatus,
        )
    }

    override suspend fun files(
        gameId: String,
        previewVersion: Int?,
    ): AppResult<GamePackage, AppError> =
        if (previewVersion == null) games.files(gameId) else api.get("games/$gameId/builds/$previewVersion") { it.gamePackage() }

    override suspend fun room(
        gameId: String,
        roomId: String,
    ): AppResult<Room, AppError> {
        val game =
            games.peek(gameId) ?: when (val answer = games.load(gameId)) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return answer
            }
        return when (val check = rooms.check(game, roomId)) {
            is RoomCheck.Found -> AppResult.success(check.details.room)
            is RoomCheck.Failed ->
                AppResult.failure(
                    check.error
                        ?: if (check.problem == RoomProblem.Gone) AppError.Local.NotFound(roomId) else AppError.Network.NoConnection(),
                )
        }
    }

    override suspend fun recordPlay(
        gameId: String,
        version: Int,
    ) {
        games.countPlay(gameId, version)
    }

    override fun releases(gameId: String): Flow<ReleaseNotice> = games.releases(gameId).map {
        ReleaseNotice(it.version, it.reloadAt?.toDouble())
    }
}
