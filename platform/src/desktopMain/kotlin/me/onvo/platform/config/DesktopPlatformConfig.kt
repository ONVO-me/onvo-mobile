package me.onvo.platform.config

actual fun providePlatformConfig(): PlatformConfig = PlatformConfig(
    apiBaseUrl = System.getenv("ONVO_API_BASE_URL")?.trim()?.takeIf { it.startsWith("http") },
    facebookAppId = System.getenv("ONVO_FB_APP_ID")?.trim()?.takeIf { it.isNotEmpty() },
    snapClientId = System.getenv("SCSDK_CLIENT_ID")?.trim()?.takeIf { it.isNotEmpty() },
)
