package me.onvo.play.bundles

import me.onvo.play.contract.PlayGame
import me.onvo.play.network.WebAddress

/** The public places a published game can come from, in the order the browser player asks them. */
internal data class BundleSource(
    /** The description of a build whose files are on the CDN. */
    val archive: String,
    /** The whole game as text. Older servers have it, and pages that were published through them. */
    val bundle: String,
) {
    companion object {
        private val archiveHosts = setOf("cdn.onvo.me", "cdn.oblien.com")

        /** @param web origin of the ONVO site. Only when it is a local server may a game come from one. */
        fun all(
            game: PlayGame,
            web: String,
        ): List<BundleSource> {
            // Without a digest nothing could tell the right bytes from wrong ones on the edge.
            val digest = game.sha256
            val page = game.pageURL
            val edge = if (digest != null && page != null) edge(page, digest, allowsLocal = isLocal(web)) else null
            return listOfNotNull(edge, site(game, web))
        }

        /** Two inert files next to the published page. Null when the address is not a plain one. */
        fun edge(
            page: String,
            digest: String,
            allowsLocal: Boolean = false,
        ): BundleSource? {
            val address = WebAddress.parse(page)?.takeIf { it.isPlain && isSecure(it, allowsLocal) } ?: return null
            if (!isReleaseDigest(digest)) return null
            return at(address.copy(path = address.path.removeSuffix("/")), digest, "game.txt")
        }

        /** ONVO's own copy. It returns exactly this build, or nothing once a newer one is live. */
        fun site(
            game: PlayGame,
            web: String,
        ): BundleSource? {
            val address = WebAddress.parse(web)?.takeIf { isSecure(it, allowsLocal = true) } ?: return null
            val folder = address.copy(path = "/game/" + WebAddress.encodePart(game.id), query = null, fragment = null)
            return at(folder, game.sha256, "game.js")
        }

        private fun at(
            folder: WebAddress,
            digest: String?,
            bundleName: String,
        ): BundleSource {
            fun file(name: String) =
                folder.copy(path = "${folder.path}/$name", query = digest?.let { "digest=" + WebAddress.encodePart(it) })
            return BundleSource(archive = file("game.json").toString(), bundle = file(bundleName).toString())
        }

        /** Where archives may lie: ONVO's CDN. A development server on this very device may keep its own. */
        fun isArchiveHost(
            url: String,
            web: String,
        ): Boolean {
            val address = WebAddress.parse(url)?.takeIf { it.userInfo == null } ?: return false
            if (address.isLocal) return isLocal(web) && address.port == WebAddress.parse(web)?.port
            return address.scheme == "https" &&
                address.port == null &&
                (address.host in archiveHosts || address.host.endsWith(".cdn.oblien.com"))
        }

        private fun isLocal(url: String) = WebAddress.parse(url)?.isLocal == true

        private fun isSecure(
            address: WebAddress,
            allowsLocal: Boolean,
        ) = address.scheme == "https" || (allowsLocal && address.isLocal)
    }
}
