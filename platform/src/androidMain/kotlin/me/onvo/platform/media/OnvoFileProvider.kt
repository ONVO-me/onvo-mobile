package me.onvo.platform.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import me.onvo.platform.R

/**
 * Lets another app read or write one file of this app. Only two folders of the cache can be reached:
 * files made for sharing, and the empty files the camera fills.
 */
class OnvoFileProvider : FileProvider(R.xml.onvo_files) {
    companion object {
        internal const val SHARED = "shared"

        fun uriFor(
            context: Context,
            file: File,
        ): Uri = getUriForFile(context, "${context.packageName}.files", file)
    }
}
