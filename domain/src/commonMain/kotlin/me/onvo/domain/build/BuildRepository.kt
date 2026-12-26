package me.onvo.domain.build

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.games.GamePackage

/**
 * A creator's projects: the listing, the uploaded builds, the check and the release.
 *
 * The way into the Store is [create], [commitUpload], [review] and [publish]. Read failures with
 * [ProjectFailure.of]. Every change of a project shows in [observe] on every screen.
 *
 * Pictures go up with `UploadsRepository` and `UploadKind.GameImage`.
 */
interface BuildRepository {
    // Projects

    /** The newest first. Null lists all of them. */
    fun projects(isPublished: Boolean? = null): PageSource<Project>

    /** What is known without asking. */
    fun peek(game: String): Project?

    fun observe(game: String): Flow<Project?>

    /** @param isFresh never answers with the copy for reading without a connection. */
    suspend fun project(
        game: String,
        isFresh: Boolean = false,
    ): AppResult<Project, AppError>

    /** Asking twice with the same ID does not make two games. */
    suspend fun create(game: NewGame): AppResult<Project, AppError>

    /** [ProjectFailure.Conflict] means that the project was edited somewhere else: read it again. */
    suspend fun update(edit: GameEdit): AppResult<Project, AppError>

    /**
     * Games that were just made on this phone, or got new files from it. Whoever shows a list of
     * projects reads them again.
     */
    val arrivals: Flow<String> get() = emptyFlow()

    // Builds

    fun builds(game: String): PageSource<GameBuild>

    /** One build with its files, for the private preview. */
    suspend fun preview(
        game: String,
        version: Int,
    ): AppResult<GamePackage, AppError>

    /**
     * Permission to send one archive to the CDN. The same archive gets the same upload again, so a
     * permit that ran out can be asked for once more.
     */
    suspend fun requestUpload(
        game: String,
        archive: ArchiveDeclaration,
    ): AppResult<UploadPermit, AppError>

    /**
     * Makes a build out of an archive that arrived, with the listing as it is now. Safe to repeat:
     * the same archive with the same listing is the same build.
     *
     * @param key opens the archive. It goes to the server and nowhere else.
     */
    suspend fun commitUpload(
        game: String,
        archive: ArchiveDeclaration,
        key: String,
        uploadId: String,
    ): AppResult<GameBuild, AppError>

    /** Makes a new build out of the files of an older one, with the listing as it is now. */
    suspend fun reuse(
        version: Int,
        game: String,
    ): AppResult<GameBuild, AppError>

    // Release

    suspend fun review(
        version: Int,
        game: String,
    ): AppResult<GameReview, AppError>

    /** Who is playing right now. */
    suspend fun impact(game: String): AppResult<GameImpact, AppError>

    /**
     * Puts a build into the Store.
     *
     * @param expecting the version that is live now, from the project or [impact]. Null says that
     *   nothing is live. [ProjectFailure.LiveChanged] means that this is not true any more.
     */
    suspend fun publish(
        version: Int,
        game: String,
        expecting: Int?,
        notice: UpdateNotice = UpdateNotice.Notify,
    ): AppResult<Project, AppError>

    suspend fun unpublish(game: String): AppResult<Project, AppError>

    /** Makes the private link, or moves it to another build. */
    suspend fun setPlayLink(
        version: Int,
        game: String,
    ): AppResult<GamePlayLink, AppError>

    /** Nobody can open the old address afterwards. A new link gets another one. */
    suspend fun removePlayLink(game: String): EmptyResult<AppError>

    /**
     * The versions that somebody else, such as an agent, sends to a game while this is collected.
     * Starts from the newest version that is known here. Also works for a game that the agent has
     * yet to register.
     */
    fun newVersions(game: String): Flow<Int>

    // The plan of the Build tab, for one account on this phone

    /** @property picture the bytes of the picture, null without one. */
    class SavedPlan(
        val plan: GamePlan,
        val picture: ByteArray?,
    )

    suspend fun loadPlan(): SavedPlan?

    /** An empty plan deletes it. Without a new [picture] the saved one stays. */
    suspend fun savePlan(
        plan: GamePlan,
        picture: ByteArray? = null,
    )
}

/** What the server wants to know about an encrypted archive before and after it was sent. */
data class ArchiveDeclaration(
    /** `index.html` first, or `game.js` alone. The order counts. */
    val files: List<GamePackage.File>,
    val size: Long,
    val sha256: String,
    /** SHA-256 of the key as text, in hexadecimal digits. */
    val keySha256: String,
)

/** Lets one archive onto the CDN. The token is a secret, so a permit never describes itself. */
class UploadPermit(
    val uploadId: String,
    val token: String,
    val url: String,
) {
    override fun toString(): String = "UploadPermit"
}
