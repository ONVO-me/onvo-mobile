package me.onvo.upload

import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.domain.build.ArchiveDeclaration
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.GameEdit
import me.onvo.domain.build.GameImage
import me.onvo.domain.build.NewGame
import me.onvo.domain.games.GamePackage
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.play.bundles.PackedGame
import me.onvo.upload.cdn.CdnPermit

/** What an upload needs from the API. */
interface UploadServer {
    /** The same ID again answers with the project that is there. */
    suspend fun create(target: UploadTarget.NewGame): AppResult<Unit, AppError>

    /** Makes [picture] the only picture of a project that has just been made. */
    suspend fun setCover(
        game: String,
        picture: ByteArray,
    ): AppResult<Unit, AppError>

    /** Permission to send one archive to the CDN. The same archive gets the same upload again. */
    suspend fun permit(
        game: String,
        archive: PackedGame,
    ): AppResult<CdnPermit, AppError>

    /**
     * Makes a build out of an archive that arrived, with the listing as it is now. Safe to
     * repeat: the same archive with the same listing is the same build.
     * @return the version of the build.
     */
    suspend fun commit(
        game: String,
        archive: PackedGame,
        uploadId: String,
    ): AppResult<Int, AppError>
}

/** A refusal of the API inside the upload. */
internal class ServerException(
    val error: AppError,
) : Exception(error.cause)

internal fun <T> AppResult<T, AppError>.orThrow(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> throw ServerException(error)
}

/** [BuildRepository] as the only one that talks to the API. */
class BuildUploadServer(
    private val builds: BuildRepository,
    private val pictures: UploadsRepository,
) : UploadServer {
    override suspend fun create(target: UploadTarget.NewGame): AppResult<Unit, AppError> {
        val game = NewGame(target.listing, target.id)
        val answer = builds.create(game)
        // The answer may be lost, or say that somebody has the ID. Both can mean that it worked.
        val error = (answer as? AppResult.Failure)?.error ?: return AppResult.success(Unit)
        val isUnclear = error.isOffline || error.status == 409 || (error.status ?: 0) >= 500
        if (!isUnclear) return AppResult.failure(error)
        return when (val found = builds.project(target.id, isFresh = true)) {
            is AppResult.Success -> AppResult.success(Unit)
            // It really did not arrive, and the same ID makes the second try safe.
            is AppResult.Failure ->
                if (found.error.isNotFound &&
                    !error.isConflict
                ) {
                    builds.create(game).map { }
                } else {
                    AppResult.failure(error)
                }
        }
    }

    override suspend fun setCover(
        game: String,
        picture: ByteArray,
    ): AppResult<Unit, AppError> {
        val project =
            when (val answer = builds.project(game, isFresh = true)) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return answer
            }
        // An earlier try arrived, and only its answer was lost.
        if (project.cover != null) return AppResult.success(Unit)
        val file =
            when (val answer = pictures.upload(picture, UploadKind.GameImage)) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return answer
            }
        return builds.update(GameEdit(project, gallery = listOf(GameImage.Uploaded(file.id)))).map { }
    }

    private val AppError.isConflict: Boolean get() = status == 409

    override suspend fun permit(
        game: String,
        archive: PackedGame,
    ): AppResult<CdnPermit, AppError> = builds.requestUpload(game, archive.declaration).map { CdnPermit(it.uploadId, it.token, it.url) }

    override suspend fun commit(
        game: String,
        archive: PackedGame,
        uploadId: String,
    ): AppResult<Int, AppError> = builds.commitUpload(game, archive.declaration, archive.key, uploadId).map { it.version }

    private val PackedGame.declaration: ArchiveDeclaration
        get() = ArchiveDeclaration(files.map { GamePackage.File(it.path, it.bytes) }, size, sha256, keySHA256)
}
