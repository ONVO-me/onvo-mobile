package me.onvo.feature.studio.upload

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import co.touchlab.kermit.Logger
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUploads
import org.koin.android.ext.android.inject

/** Shows a running upload in the notifications, and how it ended when nobody was looking. */
class UploadService : Service() {
    private val uploads by inject<GameUploads>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notices by lazy { UploadNotices(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // The system waits only seconds for this, whatever the upload does.
        if (!stand(uploads.current.value)) return stopSelf()
        scope.launch {
            uploads.current.collect { upload ->
                if (upload?.isRunning == true) {
                    notices.show(upload)
                    // The system drops notifications that change more often.
                    delay(500.milliseconds)
                } else {
                    end(upload)
                }
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        // Every start needs its answer, also one that comes while the service is there.
        stand(uploads.current.value)
        if (intent?.action == STOP) uploads.stop()
        return START_NOT_STICKY
    }

    private fun stand(upload: GameUpload?): Boolean = try {
        val notice = notices.running(upload)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(UploadNotices.RUNNING, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(UploadNotices.RUNNING, notice)
        }
        true
    } catch (error: IllegalStateException) {
        Logger.withTag("Upload").i(error) { "The upload has no place in front" }
        false
    }

    private fun end(upload: GameUpload?) {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else stopForeground(true)
        if (upload != null && !notices.isAppInFront) notices.ended(upload)
        stopSelf()
    }

    /** Android allows this kind of work for some hours a day. What has arrived stays. */
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        uploads.stop()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val STOP = "me.onvo.upload.STOP"
    }
}
