package me.onvo.core.format

import java.util.TimeZone

/** `java.util` and not `java.time`, which old Android versions do not have. */
internal actual fun zoneOffsetSeconds(
    epochSeconds: Long,
    zone: String?,
): Int {
    val rules = if (zone == null) TimeZone.getDefault() else TimeZone.getTimeZone(zone)
    return rules.getOffset(epochSeconds * 1000) / 1000
}
