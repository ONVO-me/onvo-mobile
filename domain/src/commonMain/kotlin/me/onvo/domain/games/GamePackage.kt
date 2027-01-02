package me.onvo.domain.games

import kotlinx.collections.immutable.ImmutableList

/** The files of one release. Check them against the digest before running them. */
data class GamePackage(
    val game: String,
    val version: Int,
    val sha256: String,
    val manifest: GameManifest,
    val delivery: Delivery,
    val creator: String? = null,
    val storeStatus: String? = null,
) {
    sealed interface Delivery {
        /** An encrypted archive on the CDN. */
        data class Archive(
            val url: String,
            /** Part of what the digest of the release covers. */
            val fileId: String,
            val size: Long,
            val sha256: String,
            val key: String,
            val files: ImmutableList<File>,
        ) : Delivery {
            /** The key opens the files, so it stays out of logs. */
            override fun toString(): String = "Archive(size=$size, files=${files.size})"
        }

        /** Older servers send the whole game as one text of up to 12 MB. */
        data class Bundle(
            val text: String,
        ) : Delivery {
            override fun toString(): String = "Bundle(length=${text.length})"
        }
    }

    data class File(
        val path: String,
        val bytes: Long,
    )
}

/** A newer build is live. With [reloadAt] the game restarts for everyone at that time. */
data class ReleaseNotice(
    val version: Int,
    /** UTC milliseconds. */
    val reloadAt: Long? = null,
)
