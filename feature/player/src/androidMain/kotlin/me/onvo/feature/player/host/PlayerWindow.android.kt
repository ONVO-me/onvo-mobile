package me.onvo.feature.player.host

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.PowerManager
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import me.onvo.domain.play.PlayStage
import me.onvo.feature.player.service.RoomNotifications
import me.onvo.feature.player.voice.MicrophoneGate
import me.onvo.play.contract.PlayGame
import org.koin.compose.koinInject

@Composable
actual fun PlayerWindow(
    stage: PlayStage,
    orientation: PlayGame.Orientation?,
    keepsAwake: Boolean,
    onExpand: () -> Unit,
) {
    val activity = LocalContext.current.findActivity() ?: return
    val isPlaying = stage == PlayStage.FullScreen
    val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET

    DisposableEffect(activity) {
        GameParking.open(activity)
        onDispose { GameParking.close(activity) }
    }
    MicrophoneQuestion()
    OpenedFromNotification(activity, onExpand)

    if (isPlaying && !isTablet) {
        DisposableEffect(activity, orientation) {
            val before = activity.requestedOrientation
            activity.requestedOrientation =
                when (orientation) {
                    PlayGame.Orientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    PlayGame.Orientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    PlayGame.Orientation.Any -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                    // Nobody knows yet, so nothing turns.
                    null -> before
                }
            onDispose { activity.requestedOrientation = before }
        }
    }
    if (isPlaying) {
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(activity) {
            val restore = activity.window.goFullScreen()
            onDispose(restore)
        }
        // Enable Sustained Performance Mode on supported devices during full-screen play to avoid
        // thermal clock-throttling cliffs on long 3D WebGL sessions, releasing on pause/exit.
        DisposableEffect(activity, lifecycleOwner) {
            val supported =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    activity.getSystemService(PowerManager::class.java)?.isSustainedPerformanceModeSupported == true
            if (!supported) {
                onDispose {}
            } else {
                fun setSustained(enabled: Boolean) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        runCatching { activity.window.setSustainedPerformanceMode(enabled) }
                    }
                }
                val observer =
                    LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> setSustained(true)
                            Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> setSustained(false)
                            else -> Unit
                        }
                    }
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    setSustained(true)
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    setSustained(false)
                }
            }
        }
    }
    if (isPlaying && keepsAwake) {
        DisposableEffect(activity) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }
}

/** Returns the way back to the window of the app. */
private fun Window.goFullScreen(): () -> Unit {
    val controller = WindowCompat.getInsetsController(this, decorView)
    val oldBehavior = controller.systemBarsBehavior
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.systemBars())

    // The keyboard and dialogs of the page bring the bars back, and they go again with them.
    val onFocus =
        android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    decorView.viewTreeObserver.addOnWindowFocusChangeListener(onFocus)

    val oldCutout = if (Build.VERSION.SDK_INT >= 28) attributes.layoutInDisplayCutoutMode else 0
    if (Build.VERSION.SDK_INT >= 28) {
        val everywhere =
            if (Build.VERSION.SDK_INT >= 30) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        attributes = attributes.apply { layoutInDisplayCutoutMode = everywhere }
    }
    return {
        decorView.viewTreeObserver.removeOnWindowFocusChangeListener(onFocus)
        controller.show(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = oldBehavior
        if (Build.VERSION.SDK_INT >= 28) attributes = attributes.apply { layoutInDisplayCutoutMode = oldCutout }
    }
}

/** The system asks in front of the activity, so the question starts here. */
@Composable
private fun MicrophoneQuestion() {
    val gate = koinInject<MicrophoneGate>()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { gate.answered() }
    DisposableEffect(gate, launcher) {
        val ask: (Array<String>) -> Unit = launcher::launch
        gate.open(ask)
        onDispose { gate.close(ask) }
    }
}

@Composable
private fun OpenedFromNotification(
    activity: Activity,
    onExpand: () -> Unit,
) {
    val expand by rememberUpdatedState(onExpand)
    DisposableEffect(activity) {
        fun read(intent: Intent?) {
            if (intent?.getBooleanExtra(RoomNotifications.EXTRA_EXPAND, false) != true) return
            // The same intent is there again after the screen was turned.
            intent.removeExtra(RoomNotifications.EXTRA_EXPAND)
            expand()
        }
        read(activity.intent)
        val listener = Consumer<Intent>(::read)
        val host = activity as? ComponentActivity
        host?.addOnNewIntentListener(listener)
        onDispose { host?.removeOnNewIntentListener(listener) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Tablets and unfolded phones turn freely and show every game in the shape it has. */
private const val TABLET = 600
