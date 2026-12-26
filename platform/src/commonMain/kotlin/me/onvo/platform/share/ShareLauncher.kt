package me.onvo.platform.share

/** Hands texts, links and pictures to other apps. */
interface ShareLauncher {
    /**
     * Opens the share sheet of the system.
     *
     * @param title stands above the text in the preview, with [picture] beside it.
     * @return false when nothing could open.
     */
    suspend fun share(
        text: String,
        title: String? = null,
        picture: ByteArray? = null,
    ): Boolean

    /** Opens the share sheet of the system with a PNG. */
    suspend fun sharePicture(
        png: ByteArray,
        title: String? = null,
    ): Boolean

    /** True when [app] is on this device. */
    fun has(app: ShareApp): Boolean

    /**
     * Goes straight into an app: into its story editor, if it has one.
     *
     * @return false when the app is not there or takes no pictures.
     */
    suspend fun sendPicture(
        png: ByteArray,
        app: ShareApp,
    ): Boolean

    /** Keeps a PNG in the photos of this device. */
    suspend fun savePicture(
        png: ByteArray,
        name: String,
    ): SaveResult
}

enum class ShareApp { Instagram, Snapchat }

enum class SaveResult {
    Saved,

    /** The person did not allow it. Only old versions of Android ask. */
    Denied,
    Failed,
}

expect fun shareLauncher(): ShareLauncher
