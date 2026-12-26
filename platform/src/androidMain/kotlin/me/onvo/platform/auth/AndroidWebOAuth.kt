package me.onvo.platform.auth

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsIntent
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import me.onvo.platform.system.AndroidActivityHolder

/**
 * Opens the page of the provider in a browser tab on top of the app and waits for
 * [onOAuthRedirectIntent]. The tab belongs to the task of the app, so the way back closes it. When
 * the app is in front again without an answer, the person closed the tab.
 */
class AndroidWebOAuthLauncher : WebOAuthLauncher {
    override suspend fun launch(
        authorizationUrl: String,
        callbackScheme: String,
    ): OAuthLaunchResult =
        withContext(Dispatchers.Main) {
            val activity = AndroidActivityHolder.current() ?: return@withContext OAuthLaunchResult.Failed("The app is not in front")
            val answer = OnvoOAuthBus.awaitNext()
            val way = WayBack(activity)
            activity.application.registerActivityLifecycleCallbacks(way)
            try {
                CustomTabsIntent.Builder()
                    .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                    .setColorScheme(CustomTabsIntent.COLOR_SCHEME_SYSTEM)
                    .setShowTitle(true)
                    .build()
                    .launchUrl(activity, Uri.parse(authorizationUrl))
                answerOrReturn(answer, way)
            } catch (_: ActivityNotFoundException) {
                OAuthLaunchResult.Failed("There is no browser")
            } finally {
                activity.application.unregisterActivityLifecycleCallbacks(way)
                OnvoOAuthBus.cancel(answer)
            }
        }

    private suspend fun answerOrReturn(
        answer: CompletableDeferred<OAuthLaunchResult>,
        way: WayBack,
    ): OAuthLaunchResult =
        coroutineScope {
            val closed = async {
                way.isBack.await()
                // The answer and the return to the app come at nearly the same time.
                delay(GRACE)
            }
            select {
                answer.onAwait { it }
                closed.onAwait { OAuthLaunchResult.Cancelled }
            }.also { closed.cancel() }
        }

    /** Sees the app leave the screen and come back. A rotation makes a new activity of the same kind. */
    private class WayBack(origin: Activity) : Application.ActivityLifecycleCallbacks {
        private val kind = origin.javaClass
        private var hasLeft = false
        val isBack = CompletableDeferred<Unit>()

        override fun onActivityStopped(activity: Activity) {
            if (activity.javaClass == kind && !activity.isChangingConfigurations) hasLeft = true
        }

        override fun onActivityResumed(activity: Activity) {
            if (activity.javaClass == kind && hasLeft) isBack.complete(Unit)
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private companion object {
        val GRACE = 600.milliseconds
    }
}

actual class WebOAuthLauncherFactory {
    actual fun create(): WebOAuthLauncher = AndroidWebOAuthLauncher()
}
