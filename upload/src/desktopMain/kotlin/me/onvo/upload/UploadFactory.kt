package me.onvo.upload

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.upload.cdn.GameCdn
import me.onvo.upload.cdn.OkHttpCdnTransport

/** Where the archives of games go. Only a build against a local server names another place. */
class CdnAddress(
    val url: String = GameCdn.ADDRESS,
)

/**
 * The [GameUploads] of an app. It should exist once.
 *
 * @param root a private folder that no backup contains.
 */
fun gameUploads(
    root: File,
    scope: CoroutineScope,
    opener: SourceOpener,
    builds: BuildRepository,
    pictures: UploadsRepository,
    session: SessionStore,
    isOnline: Flow<Boolean>,
    address: CdnAddress = CdnAddress(),
): GameUploads = UploadCenter(
    root = root,
    scope = scope,
    opener = opener,
    server = BuildUploadServer(builds, pictures),
    cdn = GameCdn(OkHttpCdnTransport(), address.url),
    owners = session.state.map(::owner),
    connections = isOnline.filter { it }.map { },
)

private fun owner(state: SessionState): UploadOwner = when (state) {
    SessionState.Launching -> UploadOwner.Unknown
    is SessionState.Member -> UploadOwner.Member(state.id)
    SessionState.Guest, SessionState.SignedOut -> UploadOwner.Nobody
}
