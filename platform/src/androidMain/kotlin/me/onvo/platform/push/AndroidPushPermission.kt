package me.onvo.platform.push

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder
import me.onvo.platform.system.AndroidActivityHolder

actual class PushPermissionFactory {
    actual fun create(tokens: PushTokenProvider): PushPermission = AndroidPushPermission(AppContextHolder.require(), tokens)
}

private class AndroidPushPermission(
    private val context: Context,
    private val tokens: PushTokenProvider,
) : PushPermission {
    private val memory = context.getSharedPreferences("onvo_push", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())
    override val access: StateFlow<PushAccess> = current.asStateFlow()

    override fun refresh() {
        current.value = read()
    }

    override suspend fun request(): PushAccess {
        if (read() == PushAccess.Askable) promptSystemPermission()
        refresh()
        return current.value
    }

    private suspend fun promptSystemPermission() = withContext(Dispatchers.Main.immediate) {
        val activity = AndroidActivityHolder.current() as? ComponentActivity ?: return@withContext
        suspendCancellableCoroutine { waiting ->
            val launcher =
                activity.activityResultRegistry.register(KEY, ActivityResultContracts.RequestPermission()) { isGranted ->
                    // Two refusals are final, and one is also what a closed question gives.
                    if (!isGranted && !activity.shouldShowRequestPermissionRationale(PERMISSION)) {
                        memory.edit().putBoolean(REFUSED, true).apply()
                    }
                    if (waiting.isActive) waiting.resume(Unit)
                }
            waiting.invokeOnCancellation { launcher.unregister() }
            launcher.launch(PERMISSION)
        }
    }

    override fun openSettings() {
        val page =
            if (Build.VERSION.SDK_INT >= 26) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                appPage()
            }
        try {
            context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(appPage().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun appPage() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    private fun read(): PushAccess = when {
        !tokens.isConfigured -> PushAccess.Unavailable
        NotificationManagerCompat.from(context).areNotificationsEnabled() -> PushAccess.Granted
        Build.VERSION.SDK_INT < 33 || memory.getBoolean(REFUSED, false) -> PushAccess.Denied
        else -> PushAccess.Askable
    }

    private companion object {
        const val PERMISSION = Manifest.permission.POST_NOTIFICATIONS
        const val KEY = "onvo.push.permission"
        const val REFUSED = "refused"
    }
}
