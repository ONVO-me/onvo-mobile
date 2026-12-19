package me.onvo.platform.config

import android.content.pm.PackageManager
import me.onvo.platform.AppContextHolder

actual fun providePlatformConfig(): PlatformConfig {
    val ctx = AppContextHolder.applicationContext ?: return PlatformConfig()
    val metaData =
        runCatching {
            @Suppress("DEPRECATION")
            ctx.packageManager.getApplicationInfo(ctx.packageName, PackageManager.GET_META_DATA).metaData
        }.getOrNull()
    val apiBase = metaData?.getString("ONVO_API_BASE_URL")?.trim()?.takeIf { it.startsWith("http") }
    val fbAppId = metaData?.getString("ONVO_FB_APP_ID")?.trim()?.takeIf { it.isNotEmpty() }
    val snapId = metaData?.getString("SCSDKClientId")?.trim()?.takeIf { it.isNotEmpty() }
    return PlatformConfig(
        apiBaseUrl = apiBase,
        facebookAppId = fbAppId,
        snapClientId = snapId,
    )
}
