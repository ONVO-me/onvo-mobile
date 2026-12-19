package me.onvo.composeApp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.google.firebase.FirebaseApp
import me.onvo.composeApp.di.appModules
import me.onvo.onvo.BuildConfig
import me.onvo.platform.auth.onOAuthRedirectIntent
import me.onvo.platform.push.handleNotificationTap
import me.onvo.platform.system.AndroidActivityHolder
import me.onvo.platform.system.PlatformDeepLinkBus
import me.onvo.ui.feature.notifications.LocalEnableAlerts
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val demoMode = BuildConfig.DEBUG && intent?.getBooleanExtra(EXTRA_DEMO_MODE, false) == true
        if (demoMode) {
            stopKoin()
            startKoin {
                androidContext(applicationContext)
                modules(appModules(demoMode = true))
            }
        }

        handleInboundIntent(intent)
        if (savedInstanceState == null && !demoMode) {
            handleNotificationTap(intent)
        }

        setContent {
            val needsPermission =
                remember(demoMode) {
                    mutableStateOf(
                        !demoMode &&
                            Build.VERSION.SDK_INT >= 33 &&
                            FirebaseApp.getApps(this).isNotEmpty() &&
                            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED,
                    )
                }
            val launcher =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    needsPermission.value = false
                }
            val enable: (() -> Unit)? =
                if (needsPermission.value) {
                    { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                } else {
                    null
                }
            CompositionLocalProvider(LocalEnableAlerts provides enable) {
                App(demoMode = demoMode)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AndroidActivityHolder.setCurrent(this)
    }

    override fun onPause() {
        super.onPause()
        AndroidActivityHolder.setCurrent(null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationTap(intent)
        handleInboundIntent(intent)
    }

    private fun handleInboundIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        val raw = uri.toString()
        if (uri.scheme == "onvo" && uri.host == "oauth") {
            onOAuthRedirectIntent(raw)
        } else if (uri.scheme == "onvo" || uri.host == "onvo.me" || uri.host == "www.onvo.me") {
            PlatformDeepLinkBus.onIncomingUrl(raw)
        }
    }

    companion object {
        const val EXTRA_DEMO_MODE: String = "onvo_demo"
    }
}
