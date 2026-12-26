package me.onvo.play.session

import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.RoomLink
import me.onvo.play.json.RawJSON

/** Which documents a game reaches. It cannot choose the owner, the game or the account. */
internal class PageDocuments(
    game: PlayGame,
    service: PlayService?,
    device: DocumentStore,
) {
    /** `account` when saves follow the player to other devices. */
    val mode: String
    private val own: DocumentStore?
    private val shared: DocumentStore? = if (game.isPreview) null else service?.sharedDocuments

    init {
        if (!game.isPreview && service != null && service.hasAccount) {
            // Without its store a save has to fail. Kept only on this device it would look safe,
            // and be missing everywhere else.
            mode = "account"
            own = service.accountDocuments
        } else {
            mode = "device"
            own = device
        }
    }

    suspend fun run(
        request: StorageRequest,
        link: RoomLink?,
    ): RawJSON = when (val scope = request.scope) {
        StorageRequest.Scope.Own -> request.run(own ?: throw PlayError("storage_unavailable"))
        StorageRequest.Scope.Shared -> request.run(shared)
        is StorageRequest.Scope.Room -> request.run((link ?: throw PlayError("offline")).documents(scope.collection))
    }
}
