package me.onvo.data.config

import me.onvo.data.BuildConfig

/**
 * Android base-URL provider. Defaults to production (`api.onvo.me`). Override via the Gradle
 * properties `onvo.apiBaseUrl` / `onvo.uploadBaseUrl` / `onvo.cdnBaseUrl` / `onvo.webBaseUrl` (wired into
 * [BuildConfig] in `data/build.gradle.kts`) to target a local backend — e.g.
 * `-Ponvo.apiBaseUrl=http://10.0.2.2:1010/` for the emulator, or the host LAN IP /
 * `http://127.0.0.1:11010/` (+ `adb reverse`) for a real device.
 */
actual fun platformBaseUrlProvider(): BaseUrlProvider = StaticBaseUrlProvider(
    resolveBackendConfig(
        apiOverride = BuildConfig.ONVO_API_BASE_URL,
        uploadOverride = BuildConfig.ONVO_UPLOAD_BASE_URL,
        cdnOverride = BuildConfig.ONVO_CDN_BASE_URL,
        webOverride = BuildConfig.ONVO_WEB_BASE_URL,
    ),
)
