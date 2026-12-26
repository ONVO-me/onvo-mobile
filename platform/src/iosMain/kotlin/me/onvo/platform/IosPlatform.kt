@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.platform

import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIDevice

@OptIn(ExperimentalNativeApi::class)
actual fun providePlatformInfo(): PlatformInfo {
    val version =
        (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
            ?.takeIf(String::isNotBlank)
            ?: "4.0.0"
    val cacheDir =
        (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String)
            ?.let { "$it/onvo" }
            ?.also { NSFileManager.defaultManager.createDirectoryAtPath(it, true, null, null) }
    val privateDir =
        (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).firstOrNull() as? String)
            ?.let { "$it/onvo" }
            ?.also { NSFileManager.defaultManager.createDirectoryAtPath(it, true, null, null) }
    return PlatformInfo(
        name = "iOS",
        version = UIDevice.currentDevice.systemVersion,
        deviceModel = UIDevice.currentDevice.model,
        isDebug = Platform.isDebugBinary,
        appVersion = version,
        cacheFolder = cacheDir,
        privateFolder = privateDir,
    )
}
