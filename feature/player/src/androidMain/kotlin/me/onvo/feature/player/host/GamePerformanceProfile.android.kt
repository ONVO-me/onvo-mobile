package me.onvo.feature.player.host

import android.app.ActivityManager
import android.content.Context
import android.os.Build

private const val GB = 1024L * 1024L * 1024L

internal fun GamePerformanceProfile.Companion.forContext(context: Context): GamePerformanceProfile {
    val app = context.applicationContext
    val activityManager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    val totalRamBytes =
        if (activityManager != null) {
            activityManager.getMemoryInfo(memInfo)
            memInfo.totalMem
        } else {
            4L * GB
        }
    val isLowRam = activityManager?.isLowRamDevice == true
    val density = app.resources.displayMetrics.density
    val hardware = "${Build.HARDWARE} ${Build.BOARD}"
    val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.orEmpty() else ""
    return resolve(
        isLowRam = isLowRam,
        totalRamBytes = totalRamBytes,
        sdkInt = Build.VERSION.SDK_INT,
        density = density,
        hardware = hardware,
        socModel = socModel,
    )
}
