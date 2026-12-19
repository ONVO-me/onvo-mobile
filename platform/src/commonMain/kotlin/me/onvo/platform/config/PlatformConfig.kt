package me.onvo.platform.config

/**
 * Build/bundle-provided runtime configuration values.
 * - iOS: read from `NSBundle.mainBundle.objectForInfoDictionaryKey` (ignoring empty or unexpanded
 *   `$(...)` build-setting placeholders).
 * - Android / Desktop: optional overrides, null when not configured.
 */
data class PlatformConfig(
    val apiBaseUrl: String? = null,
    val facebookAppId: String? = null,
    val snapClientId: String? = null,
)

expect fun providePlatformConfig(): PlatformConfig
