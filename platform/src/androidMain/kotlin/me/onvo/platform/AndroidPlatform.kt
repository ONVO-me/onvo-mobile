package me.onvo.platform

import android.os.Build

actual fun providePlatformInfo(): PlatformInfo = PlatformInfo(
    name = "Android",
    version = Build.VERSION.RELEASE.orEmpty(),
    // Many makers repeat their name in the model.
    deviceModel =
        if (Build.MODEL.orEmpty().startsWith(Build.MANUFACTURER.orEmpty(), ignoreCase = true)) {
            Build.MODEL.orEmpty()
        } else {
            "${Build.MANUFACTURER} ${Build.MODEL}"
        },
    // Fail CLOSED when the context is absent: a missing context must not enable
    // full-body/credential request logging in a release-flavoured build.
    isDebug =
        (
            (AppContextHolder.applicationContext?.applicationInfo?.flags ?: 0)
                and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
        ) != 0,
    appVersion = AppContextHolder.applicationContext?.let(::versionName) ?: "0.0.0",
    cacheFolder = AppContextHolder.applicationContext?.cacheDir?.path,
    privateFolder = AppContextHolder.applicationContext?.noBackupFilesDir?.path,
)

private fun versionName(context: android.content.Context): String? = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
} catch (_: android.content.pm.PackageManager.NameNotFoundException) {
    null
}

/**
 * Holder so commonMain can access the Application context without forcing every
 * actual to take it as a parameter. Set once in [me.onvo.composeApp.OnvoApplication].
 */
object AppContextHolder {
    @Volatile
    var applicationContext: android.content.Context? = null
        private set

    fun install(context: android.content.Context) {
        applicationContext = context.applicationContext
    }

    fun require(): android.content.Context = applicationContext
        ?: error("AppContextHolder.applicationContext not initialized — call install() in Application.onCreate()")

    /** Non-throwing accessor for paths where the Activity may not yet be attached. */
    fun peek(): android.content.Context? = applicationContext
}
