package me.onvo.design.text

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun uses24HourClock(): Boolean {
    val context = LocalContext.current
    // Coming back from the system settings brings a new configuration.
    return remember(context, LocalConfiguration.current) { DateFormat.is24HourFormat(context) }
}
