package me.onvo.platform

/**
 * Platform identification + capability metadata. Per SPEC.md §12 — sparing
 * use of expect/actual.
 */
data class PlatformInfo(
    val name: String, // "Android" | "iOS" | "Desktop"
    val version: String, // OS version string
    val deviceModel: String, // Pixel 8, iPhone 15, Windows 11, etc.
    val isDebug: Boolean,
    /** What people see as the version of the app, such as 1.4.0. */
    val appVersion: String = "0.0.0",
    /** Where files may stand that the server can send again. Null when there is no such place. */
    val cacheFolder: String? = null,
    /** Where drafts may stand that belong to this device and to no backup. */
    val privateFolder: String? = null,
)

expect fun providePlatformInfo(): PlatformInfo
