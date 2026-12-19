package me.onvo.platform.config

import platform.Foundation.NSBundle

actual fun providePlatformConfig(): PlatformConfig = PlatformConfig(
    apiBaseUrl = infoPlistString("ONVO_API_BASE_URL")?.takeIf { it.startsWith("http") },
    facebookAppId = infoPlistString("ONVO_FB_APP_ID"),
    snapClientId = infoPlistString("SCSDKClientId"),
)

internal fun infoPlistString(key: String): String? {
    val raw = (NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String)?.trim()
    if (raw.isNullOrEmpty() || raw.startsWith("$(")) return null
    return raw
}
