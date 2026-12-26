package me.onvo.core.format

/** Seconds that local time is ahead of UTC at a moment. [zone] is an IANA name, null means the device's zone. */
internal expect fun zoneOffsetSeconds(
    epochSeconds: Long,
    zone: String?,
): Int
