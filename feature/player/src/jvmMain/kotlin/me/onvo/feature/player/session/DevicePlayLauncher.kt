package me.onvo.feature.player.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamePackage
import me.onvo.feature.player.host.GameDocument
import me.onvo.feature.player.host.PageDocument
import me.onvo.play.bundles.GameArchive
import me.onvo.play.bundles.GameContent
import me.onvo.play.bundles.GamePage
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.session.GameSession

/**
 * Gets games onto this device and makes their engines.
 *
 * @param service the play service for one build and one sign-in.
 */
class DevicePlayLauncher(
    private val files: PlayFiles,
    private val catalog: PlayCatalog,
    private val service: (game: PlayGame, sessionID: String?) -> PlayService,
) : PlayLauncher {
    override suspend fun launch(
        gameId: String,
        previewVersion: Int?,
        card: Game?,
        needsCurrent: Boolean,
        isSignedIn: Boolean,
        onResolved: suspend (Game) -> Unit,
        progress: (Double) -> Unit,
    ): PlayLaunch = try {
        val (game, isOffline) = current(gameId, previewVersion, card, needsCurrent)
        val isPreview = previewVersion != null
        if (!isSignedIn && (isPreview || !game.allowsGuests)) throw PlayFailureException(PlayFailure.SignIn)
        onResolved(game)
        PlayLaunch(game, document(game, isPreview, progress), isOffline)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        throw error as? PlayFailureException ?: PlayFailureException(PlayFailure.of(error))
    }

    override suspend fun document(
        game: Game,
        isPreview: Boolean,
    ): GameDocument = document(game, isPreview) {}

    private data class Card(
        val game: Game,
        val isOffline: Boolean,
    )

    private suspend fun current(
        gameId: String,
        previewVersion: Int?,
        card: Game?,
        needsCurrent: Boolean,
    ): Card {
        if (previewVersion != null) return Card(card ?: catalog.preview(gameId, previewVersion).orThrow(), isOffline = false)
        val known = card ?: catalog.card(gameId, fresh = false).orThrow()
        val isStored = files.bundles.contains(known.toPlayGame())
        // The creator can turn a private link off at any time.
        if (!needsCurrent && !known.isLink && isStored) return Card(known, isOffline = false)
        return when (val fresh = catalog.card(gameId, fresh = true)) {
            is AppResult.Success -> Card(fresh.value, isOffline = false)
            is AppResult.Failure -> {
                val failure = PlayFailure.of(fresh.error)
                val canGoOn = isStored && !known.isLink && failure in setOf(PlayFailure.Offline, PlayFailure.Service)
                if (!canGoOn) throw PlayFailureException(failure)
                Card(known, isOffline = failure == PlayFailure.Offline)
            }
        }
    }

    private suspend fun document(
        game: Game,
        isPreview: Boolean,
        progress: (Double) -> Unit,
    ): GameDocument {
        val target = game.toPlayGame(isPreview)
        val content = if (target.isPreview) privateContent(target, isPreview, progress) else files.bundles.content(target, progress)
        // An older game is megabytes of text that are put together here.
        return try {
            withContext(Dispatchers.Default) { PageDocument(GamePage.of(content, target)) }
        } catch (error: Throwable) {
            content.close()
            throw error
        }
    }

    /** Private builds are not on the edge. They come inside the answer of the API. */
    private suspend fun privateContent(
        target: PlayGame,
        isPreview: Boolean,
        progress: (Double) -> Unit,
    ): GameContent {
        files.bundles.stored(target)?.let { return it }
        return when (val answer = catalog.files(target.id, target.version.takeIf { isPreview })) {
            is AppResult.Failure -> {
                val needsSignIn = answer.error is AppError.Auth || answer.error.refusal?.status == 401
                throw PlayFailureException(if (needsSignIn) PlayFailure.SignIn else PlayFailure.of(answer.error))
            }
            is AppResult.Success -> {
                val pkg = answer.value
                // Guard against a private link rotated while the safety dialog was open.
                if (pkg.game != target.id || pkg.version != target.version || pkg.sha256 != target.sha256) {
                    throw PlayFailureException(PlayFailure.Service)
                }
                when (val delivery = pkg.delivery) {
                    is GamePackage.Delivery.Archive -> files.bundles.content(delivery.toArchive(), target, progress)
                    is GamePackage.Delivery.Bundle -> {
                        val bytes = delivery.text.encodeToByteArray()
                        files.bundles.store(bytes, target)
                        GameContent.Bundle(bytes)
                    }
                }
            }
        }
    }

    override fun engine(
        game: Game,
        isPreview: Boolean,
        sessionID: String?,
        accountID: String?,
    ): PlayEngine {
        val target = game.toPlayGame(isPreview)
        val service = service(target, sessionID)
        val session =
            GameSession(
                game = target,
                service = service,
                device = files.stores.documents(target, accountID),
                solo = files.stores.soloSave(target, accountID),
            )
        return PlayEngine(target, session, service)
    }

    override suspend fun prefetch(game: Game) = files.bundles.prefetch(game.toPlayGame())

    override suspend fun size(game: Game): Long? = files.bundles.size(game.toPlayGame())

    override suspend fun remove(game: Game): Boolean = files.bundles.remove(game.toPlayGame())
}

private fun GamePackage.Delivery.Archive.toArchive() = GameArchive(
    url = url,
    fileID = fileId,
    size = size,
    sha256 = sha256,
    key = key,
    files = files.map { GameArchive.File(it.path, it.bytes) },
)

private fun <T> AppResult<T, AppError>.orThrow(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> throw PlayFailureException(PlayFailure.of(error))
}
