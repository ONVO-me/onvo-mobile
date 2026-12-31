package me.onvo.platform.push

import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.registerForRemoteNotifications
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter

/** Implemented by Swift `AppDelegate` so Kotlin can delete FCM tokens on sign-out. */
interface IosPushHost {
    fun deleteToken()
}

/**
 * Cold-start-safe Kotlin <-> Swift push bridge forwarding FCM tokens and notification taps
 * directly into ONVO 4.0's [PushTokenProvider] and [PushTaps].
 */
object IosPushBridge {
    private val currentTokenState = MutableStateFlow<String?>(null)

    internal var host: IosPushHost? = null
        private set

    fun registerHost(host: IosPushHost) {
        this.host = host
    }

    fun onTokenReceived(token: String) {
        val cleaned = token.trim()
        if (cleaned.isEmpty()) return
        currentTokenState.value = cleaned
    }

    fun onNotificationTapped(
        title: String?,
        body: String?,
        data: Map<String, String>,
    ) {
        val payload = buildMap {
            putAll(data)
            if (!title.isNullOrBlank() && !containsKey("title")) put("title", title)
            if (!body.isNullOrBlank() && !containsKey("body")) put("body", body)
        }
        PushTaps.tapped(payload)
    }

    internal fun currentToken(): String? = currentTokenState.value

    internal fun tokenFlow(): Flow<String?> = currentTokenState.asStateFlow()

    internal fun clearToken() {
        currentTokenState.value = null
        host?.deleteToken()
        UNUserNotificationCenter.currentNotificationCenter().removeAllDeliveredNotifications()
    }
}

class IosPushTokenProvider : PushTokenProvider {
    override val isConfigured: Boolean
        get() = NSBundle.mainBundle.pathForResource("GoogleService-Info", ofType = "plist") != null

    override suspend fun currentToken(): String? = IosPushBridge.currentToken()

    override fun tokenStream(): Flow<String?> = IosPushBridge.tokenFlow()

    override suspend fun forget(): Boolean {
        IosPushBridge.clearToken()
        return true
    }
}

class IosPushPermission(
    private val tokens: PushTokenProvider,
) : PushPermission {
    private val _access = MutableStateFlow(if (tokens.isConfigured) PushAccess.Unknown else PushAccess.Unavailable)
    override val access: StateFlow<PushAccess> = _access.asStateFlow()

    override fun refresh() {
        if (!tokens.isConfigured) {
            _access.value = PushAccess.Unavailable
            return
        }
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
            _access.value =
                when (settings?.authorizationStatus) {
                    UNAuthorizationStatusAuthorized,
                    UNAuthorizationStatusProvisional,
                    UNAuthorizationStatusEphemeral,
                    -> PushAccess.Granted
                    UNAuthorizationStatusDenied -> PushAccess.Denied
                    UNAuthorizationStatusNotDetermined -> PushAccess.Askable
                    else -> PushAccess.Unknown
                }
        }
    }

    override suspend fun request(): PushAccess {
        if (!tokens.isConfigured) {
            _access.value = PushAccess.Unavailable
            return PushAccess.Unavailable
        }
        val granted =
            suspendCancellableCoroutine { cont ->
                val options = UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge
                UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(options) { ok, _ ->
                    if (cont.isActive) cont.resume(ok)
                }
            }
        if (granted) {
            withContext(Dispatchers.Main) {
                UIApplication.sharedApplication.registerForRemoteNotifications()
            }
        }
        val result = if (granted) PushAccess.Granted else PushAccess.Denied
        _access.value = result
        return result
    }

    override suspend fun ask(): Boolean {
        if (!tokens.isConfigured) {
            _access.value = PushAccess.Unavailable
            return false
        }
        val status =
            suspendCancellableCoroutine { cont ->
                UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
                    val mapped =
                        when (settings?.authorizationStatus) {
                            UNAuthorizationStatusAuthorized,
                            UNAuthorizationStatusProvisional,
                            UNAuthorizationStatusEphemeral,
                            -> PushAccess.Granted
                            UNAuthorizationStatusDenied -> PushAccess.Denied
                            UNAuthorizationStatusNotDetermined -> PushAccess.Askable
                            else -> PushAccess.Unknown
                        }
                    if (cont.isActive) cont.resume(mapped)
                }
            }
        _access.value = status
        return when (status) {
            PushAccess.Granted -> true
            PushAccess.Denied -> {
                withContext(Dispatchers.Main) { openSettings() }
                false
            }
            PushAccess.Askable, PushAccess.Unknown -> request() == PushAccess.Granted
            PushAccess.Unavailable -> false
        }
    }

    override fun openSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
    }
}

private object IosNotificationChannels : NotificationChannels {
    override fun all(): List<NotificationChannels.Channel> = emptyList()

    override fun open(id: String): Boolean = false
}

actual class PushTokenProviderFactory {
    actual fun create(): PushTokenProvider = IosPushTokenProvider()
}

actual class PushPermissionFactory {
    actual fun create(tokens: PushTokenProvider): PushPermission = IosPushPermission(tokens)
}

actual fun createNotificationChannels(): NotificationChannels = IosNotificationChannels
