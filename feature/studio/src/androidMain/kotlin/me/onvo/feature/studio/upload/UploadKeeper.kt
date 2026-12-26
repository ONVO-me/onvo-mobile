package me.onvo.feature.studio.upload

import android.content.Context
import android.content.Intent
import android.os.Build
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.upload.GameUploads

/** Holds a service for as long as an upload runs, so that the system lets it finish. */
internal class UploadKeeper(
    context: Context,
    uploads: Lazy<GameUploads>,
    scope: CoroutineScope,
) {
    init {
        scope.launch(Dispatchers.Default) {
            uploads.value.current.map { it?.isRunning == true }.distinctUntilChanged().collect { isRunning ->
                if (isRunning) hold(context)
            }
        }
    }

    private fun hold(context: Context) {
        val service = Intent(context, UploadService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service) else context.startService(service)
        } catch (error: IllegalStateException) {
            // The app is in the background. The upload runs for as long as the system allows it.
            Logger.withTag("Upload").i(error) { "No service for the upload" }
        }
    }
}
