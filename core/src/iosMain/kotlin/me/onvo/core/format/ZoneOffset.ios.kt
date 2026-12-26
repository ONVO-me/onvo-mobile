package me.onvo.core.format

import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.timeZoneWithName

internal actual fun zoneOffsetSeconds(
    epochSeconds: Long,
    zone: String?,
): Int {
    val tz = (zone?.let { NSTimeZone.timeZoneWithName(it) }) ?: NSTimeZone.localTimeZone
    val date = NSDate.dateWithTimeIntervalSince1970(epochSeconds.toDouble())
    return tz.secondsFromGMTForDate(date).toInt()
}
