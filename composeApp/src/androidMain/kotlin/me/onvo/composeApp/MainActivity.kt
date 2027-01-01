package me.onvo.composeApp

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import me.onvo.composeApp.arrivals.Arrival
import me.onvo.composeApp.arrivals.arrival
import me.onvo.composeApp.shell.OnvoRoot
import me.onvo.composeApp.shell.ShellViewModel
import me.onvo.navigation.PublicAddress
import me.onvo.onvo.R
import me.onvo.platform.auth.onOAuthRedirectIntent
import me.onvo.platform.push.handleNotificationTap
import me.onvo.platform.system.AndroidActivityHolder
import me.onvo.platform.system.ScreenTurning
import me.onvo.platform.system.Turning
import org.koin.android.ext.android.get
import org.koin.androidx.viewmodel.ext.android.viewModel

/** The one window of the app. Turning it, or changing language and size, never builds it again: a game may run in it. */
class MainActivity : ComponentActivity() {
    private val shell by viewModel<ShellViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        // The splash screen was the window's background until here.
        setTheme(R.style.Theme_Onvo)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch { ScreenTurning.current.collect(::turn) }
        // What started the app before it was closed is old news when somebody comes back to it.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        setContent { OnvoRoot(shell) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (handleNotificationTap(intent)) return
        when (val arrival = intent.arrival(this, get<PublicAddress>()::read)) {
            is Arrival.Link -> shell.receive(arrival.link)
            is Arrival.Post -> shell.receive(arrival.draft)
            is Arrival.NewRoom -> shell.receiveNewRoom()
            is Arrival.GameFile -> shell.receiveFile(arrival.address)
            is Arrival.SignInAnswer -> onOAuthRedirectIntent(arrival.address)
            null -> Unit
        }
    }

    private val isTablet get() = resources.configuration.smallestScreenWidthDp >= TABLET
    private var wasTablet = false

    private fun turn(turning: Turning) {
        wasTablet = isTablet
        requestedOrientation =
            when {
                isTablet -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                turning == Turning.Upright -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                turning == Turning.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // A phone that was unfolded is a tablet now, or a rapid Landscape -> Portrait -> Landscape
        // game exit left the display sideways while the shell expects upright portrait.
        val stuckSideways =
            !isTablet &&
                ScreenTurning.current.value == Turning.Upright &&
                newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (isTablet != wasTablet || stuckSideways) turn(ScreenTurning.current.value)
    }

    override fun onStart() {
        super.onStart()
        AndroidActivityHolder.setCurrent(this)
    }

    override fun onResume() {
        super.onResume()
        AndroidActivityHolder.setCurrent(this)
        if (!isTablet &&
            ScreenTurning.current.value == Turning.Upright &&
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        ) {
            turn(Turning.Upright)
        }
    }

    override fun onDestroy() {
        AndroidActivityHolder.clearIfCurrent(this)
        super.onDestroy()
    }

    private companion object {
        const val TABLET = 600
    }
}
