package me.onvo.shared.tools.voice

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberMicrophone(onAnswer: (MicrophoneAnswer) -> Unit): Microphone {
    val answer by rememberUpdatedState(onAnswer)
    val context = LocalContext.current
    val activity = LocalActivity.current
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
            answer(
                when {
                    isAllowed -> MicrophoneAnswer.Allowed
                    activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true -> MicrophoneAnswer.Denied
                    else -> MicrophoneAnswer.Blocked
                },
            )
        }
    return remember(context, launcher) {
        object : Microphone {
            override fun ask() {
                val isAllowed = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (isAllowed) answer(MicrophoneAnswer.Allowed) else launcher.launch(Manifest.permission.RECORD_AUDIO)
            }

            override fun openSettings() {
                val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                try {
                    context.startActivity(page)
                } catch (_: ActivityNotFoundException) {
                    // Some televisions have no such page. The words on the bar still say what to do.
                }
            }
        }
    }
}
