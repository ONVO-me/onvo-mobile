package me.onvo.play.bundles

import java.io.Closeable

/** A game that is ready to run. Either form was checked against the digest of its release. */
sealed interface GameContent : Closeable {
    /** One text: a script, or a website with its files inside. */
    class Bundle(
        val data: ByteArray,
    ) : GameContent {
        override fun close() = Unit
    }

    /** Files on the disk of this device. */
    class Files(
        val files: InstalledGame,
    ) : GameContent {
        override fun close() = files.close()
    }
}

/** The same game for one more holder, who closes it for himself. */
internal fun GameContent.shared(): GameContent = when (this) {
    is GameContent.Bundle -> this
    is GameContent.Files -> GameContent.Files(files.shared())
}
