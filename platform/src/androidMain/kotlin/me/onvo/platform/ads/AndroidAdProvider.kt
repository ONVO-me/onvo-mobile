package me.onvo.platform.ads

import android.content.Context
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.platform.AppContextHolder
import me.onvo.platform.system.AndroidActivityHolder

/**
 * Coordinates off-main-thread Google Mobile Ads initialization so cold start is never blocked,
 * while guaranteeing any ad request waits cleanly if invoked before initialization completes.
 */
object AndroidAdsInit {
    private val started = AtomicBoolean(false)
    private val ready = CompletableDeferred<Unit>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun startAsync(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            runCatching {
                MobileAds.initialize(app) { ready.complete(Unit) }
            }.onFailure {
                ready.complete(Unit)
            }
        }
    }

    suspend fun awaitReady(context: Context) {
        startAsync(context)
        withTimeoutOrNull(INIT_WAIT_MS) { ready.await() }
    }

    private const val INIT_WAIT_MS = 4_000L
}

class AndroidAdProvider : AdProvider {
    // M47: the Mobile Ads SDK requires InterstitialAd.load() and .show() to be invoked on the main
    // thread — calling them from an arbitrary caller dispatcher misbehaves/crashes. Marshal the
    // whole load→show sequence onto Dispatchers.Main.
    override suspend fun showInterstitial(adUnitId: String): AdResult {
        val context = AppContextHolder.require()
        AndroidAdsInit.awaitReady(context)
        return withContext(Dispatchers.Main) {
            // Step 1: load the interstitial.
            val ad =
                suspendCancellableCoroutine<InterstitialAd?> { cont ->
                    InterstitialAd.load(
                        context,
                        adUnitId,
                        AdRequest.Builder().build(),
                        object : InterstitialAdLoadCallback() {
                            override fun onAdLoaded(loaded: InterstitialAd) {
                                if (cont.isActive) cont.resume(loaded)
                            }

                            override fun onAdFailedToLoad(error: LoadAdError) {
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                } ?: return@withContext AdResult.Failed("Interstitial failed to load")

            val activity =
                AndroidActivityHolder.current()
                    ?: return@withContext AdResult.Failed("No Activity host attached")

            // Step 2: show, suspending until the ad is dismissed.
            suspendCancellableCoroutine<AdResult> { cont ->
                ad.fullScreenContentCallback =
                    object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() {
                            if (cont.isActive) cont.resume(AdResult.Shown)
                        }

                        override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                            if (cont.isActive) cont.resume(AdResult.Failed(error.message))
                        }
                    }
                ad.show(activity)
            }
        }
    }

    override suspend fun showRewarded(adUnitId: String): AdResult = AdResult.NotAvailable

    override suspend fun showRewardedInterstitial(adUnitId: String): AdResult = AdResult.NotAvailable

    override suspend fun showAppOpen(adUnitId: String): AdResult = AdResult.NotAvailable

    // M47: a real banner needs an `AdView` hosted in the view tree (a Compose `AndroidView`
    // surface), which the current `BannerHandle { dispose() }` abstraction has nowhere to mount.
    // This remains a documented no-op stub until a banner-rendering surface exists — wiring it is
    // feature work, not a correctness fix here.
    override fun loadBanner(adUnitId: String): BannerHandle = object : BannerHandle {
        override fun dispose() = Unit
    }
}

actual class AdProviderFactory {
    actual fun create(): AdProvider = AndroidAdProvider()
}
