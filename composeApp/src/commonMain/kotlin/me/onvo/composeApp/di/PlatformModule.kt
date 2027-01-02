package me.onvo.composeApp.di

import me.onvo.domain.membership.GuestAccountResult
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember
import me.onvo.platform.ads.AdProvider
import me.onvo.platform.ads.AdProviderFactory
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInLauncherFactory
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.auth.WebOAuthLauncherFactory
import me.onvo.platform.billing.BillingManager
import me.onvo.platform.billing.BillingManagerFactory
import me.onvo.platform.billing.BillingPlatform
import me.onvo.platform.db.DatabaseFilePathProvider
import me.onvo.platform.fingerprint.DeviceFingerprintProvider
import me.onvo.platform.media.AudioPlayer
import me.onvo.platform.media.AudioPlayerFactory
import me.onvo.platform.media.MediaExporter
import me.onvo.platform.media.MediaFiles
import me.onvo.platform.media.PlatformMedia
import me.onvo.platform.media.VideoPlayer
import me.onvo.platform.media.VideoPlayerFactory
import me.onvo.platform.media.VideoTools
import me.onvo.platform.network.NetworkStatus
import me.onvo.platform.network.NetworkStatusFactory
import me.onvo.platform.push.NotificationChannels
import me.onvo.platform.push.PushPermission
import me.onvo.platform.push.PushPermissionFactory
import me.onvo.platform.push.PushTokenProvider
import me.onvo.platform.push.PushTokenProviderFactory
import me.onvo.platform.push.createNotificationChannels
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.share.shareLauncher
import me.onvo.platform.storage.LocalFileReader
import me.onvo.platform.storage.SecureStorage
import me.onvo.platform.storage.SecureStorageFactory
import me.onvo.platform.system.ActivityProvider
import me.onvo.platform.system.AppLanguages
import me.onvo.platform.system.BiometricAuthFactory
import me.onvo.platform.system.ClipboardFactory
import me.onvo.platform.system.DeepLinkHandlerFactory
import me.onvo.platform.system.GallerySaverFactory
import me.onvo.platform.system.HapticsFactory
import me.onvo.platform.system.ImagePickerFactory
import me.onvo.platform.system.ShareSheetFactory
import me.onvo.platform.system.createAppLanguages
import org.koin.dsl.module

/** The bridges to the operating system. */
val platformModule =
    module {
        single<SecureStorage> { SecureStorageFactory().create() }
        single { LocalFileReader() }
        single<DeviceFingerprintProvider> { DeviceFingerprintProvider() }
        single<DatabaseFilePathProvider> { DatabaseFilePathProvider() }
        single<WebOAuthLauncher> { WebOAuthLauncherFactory().create() }
        single<AppleSignInLauncher> { AppleSignInLauncherFactory().create() }
        single<AdProvider> { AdProviderFactory().create() }
        single<PushTokenProvider> { PushTokenProviderFactory().create() }
        single<PushPermission> { PushPermissionFactory().create(tokens = get()) }
        single<AudioPlayer> { AudioPlayerFactory().create() }
        single<VideoPlayer> { VideoPlayerFactory().create() }
        single<MediaFiles> { PlatformMedia.files }
        single<MediaExporter> { PlatformMedia.exporter }
        single<VideoTools> { PlatformMedia.video }
        single<NetworkStatus> { NetworkStatusFactory().create() }
        single { ActivityProvider() }
        single { HapticsFactory().create() }
        single { ClipboardFactory().create() }
        single { ShareSheetFactory().create() }
        single<ShareLauncher> { shareLauncher() }
        single { ImagePickerFactory().create() }
        single { BiometricAuthFactory().create() }
        single<AppLanguages> { createAppLanguages() }
        single<NotificationChannels> { createNotificationChannels() }
        single { DeepLinkHandlerFactory().create() }
        single { GallerySaverFactory().create() }
        single<BillingManager> {
            val manager = BillingManagerFactory().create()
            val membership = lazy { get<MembershipRepository>() }
            val session = lazy { get<SessionStore>() }
            manager.setJwsVerifier { tokenOrJws ->
                if (!session.value.isMember) {
                    return@setJwsVerifier when (manager.platform) {
                        BillingPlatform.AppStore -> membership.value.openGuestAccount(tokenOrJws) == GuestAccountResult.Opened
                        BillingPlatform.GooglePlay, BillingPlatform.None -> false
                    }
                }
                val result =
                    when (manager.platform) {
                        BillingPlatform.AppStore -> membership.value.linkApplePurchase(tokenOrJws)
                        BillingPlatform.GooglePlay -> membership.value.linkGooglePurchase(tokenOrJws)
                        BillingPlatform.None -> return@setJwsVerifier false
                    }
                result is me.onvo.core.result.AppResult.Success
            }
            manager
        }
    }
