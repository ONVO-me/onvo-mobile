package me.onvo.shared.tools.voice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionDenied
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@Composable
internal actual fun rememberMicrophone(onAnswer: (MicrophoneAnswer) -> Unit): Microphone {
    val latest = rememberUpdatedState(onAnswer)
    return remember {
        object : Microphone {
            override fun ask() {
                val session = AVAudioSession.sharedInstance()
                when (session.recordPermission) {
                    AVAudioSessionRecordPermissionGranted -> latest.value(MicrophoneAnswer.Allowed)
                    AVAudioSessionRecordPermissionDenied -> latest.value(MicrophoneAnswer.Blocked)
                    else -> {
                        session.requestRecordPermission { granted ->
                            dispatch_async(dispatch_get_main_queue()) {
                                latest.value(if (granted) MicrophoneAnswer.Allowed else MicrophoneAnswer.Denied)
                            }
                        }
                    }
                }
            }

            override fun openSettings() {
                val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
                UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
            }
        }
    }
}
