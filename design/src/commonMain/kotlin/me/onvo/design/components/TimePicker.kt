package me.onvo.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.format.OnvoFormat
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.uses24HourClock
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * Wheels for a time of the day, in minutes since midnight. They follow the 12 or 24 hour setting
 * of the phone. [minuteStep] is the distance between the minutes on offer.
 */
@Composable
fun TimePicker(
    minutes: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    is24Hour: Boolean = uses24HourClock(),
    minuteStep: Int = 5,
) = CappedText(1.6f) {
    val language = LocalLanguage.current
    val hour = minutes / 60 % 24
    val minute = minutes % 60
    val hours = remember(is24Hour) { hourNames(is24Hour) }
    // A time that was set elsewhere may fall between the steps. It must not change by being shown.
    val minuteValues = remember(minuteStep, minute) { ((0 until 60 step minuteStep) + minute).distinct().sorted() }
    val minuteNames = remember(minuteValues) { minuteValues.map { it.toString().padStart(2, '0') }.toImmutableList() }
    val halves = remember(language) { persistentListOf(OnvoFormat.dayHalf(false, language), OnvoFormat.dayHalf(true, language)) }
    val isAfternoon = hour >= 12
    val row = wheelRow(OnvoTheme.type.title2)

    fun set(
        newHour: Int = hour,
        newMinute: Int = minute,
    ) = onChange(newHour * 60 + newMinute)
    Box(modifier.fillMaxWidth(), Alignment.Center) {
        Box(Modifier.widthIn(max = 280.dp), Alignment.Center) {
            WheelBand(row)
            // Hours stand left of the minutes in every language.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    val place = Modifier.width(72.dp)
                    if (is24Hour) {
                        WheelPicker(hours, hour, { set(newHour = it) }, tr("ui.time.hour"), place, showsBand = false)
                    } else {
                        WheelPicker(
                            hours,
                            hour % 12,
                            { set(newHour = it + if (isAfternoon) 12 else 0) },
                            tr("ui.time.hour"),
                            place,
                            showsBand = false,
                        )
                    }
                    WheelPicker(
                        minuteNames,
                        minuteValues.indexOf(minute),
                        { set(newMinute = minuteValues[it]) },
                        tr("ui.time.minute"),
                        place,
                        showsBand = false,
                    )
                    if (!is24Hour) {
                        WheelPicker(
                            halves,
                            if (isAfternoon) 1 else 0,
                            { set(newHour = hour % 12 + it * 12) },
                            tr("ui.time.half"),
                            place,
                            style = OnvoTheme.type.headline.tabular(),
                            showsBand = false,
                            rowHeight = row,
                        )
                    }
                }
            }
        }
    }
}

/** 12 comes before 1, as on a clock. */
private fun hourNames(is24Hour: Boolean): ImmutableList<String> =
    (if (is24Hour) (0..23).map { it.toString().padStart(2, '0') } else listOf("12") + (1..11).map { it.toString() }).toImmutableList()

/** A row of a form that shows a time and opens its wheels below itself. */
@Composable
fun TimeRow(
    title: String,
    minutes: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val motion = OnvoTheme.motion
    val is24Hour = uses24HourClock()
    Column(modifier.fillMaxWidth()) {
        ActionRow(
            title,
            { isOpen = !isOpen },
            value = OnvoFormat.clock(minutes, is24Hour, LocalLanguage.current),
            enabled = enabled,
        )
        AnimatedVisibility(isOpen && enabled, enter = motion.unfold, exit = motion.fold) {
            TimePicker(minutes, onChange, Modifier.padding(bottom = OnvoSpacing.sm), is24Hour)
        }
    }
}
