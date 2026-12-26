package me.onvo.composeApp.device

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.design.glass.GlassQuality
import me.onvo.design.glass.LocalGlassQuality
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.LocalHaptics
import me.onvo.domain.settings.DevicePreferencesRepository
import org.koin.compose.koinInject

/** Brings the choices of "Appearance and language" to everything below: glass, touch and language. */
@Composable
fun DeviceChoices(
    device: DevicePreferencesRepository = koinInject(),
    language: LanguageLink = koinInject(),
    content: @Composable () -> Unit,
) {
    val choices by device.preferences.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { scope.launch { language.follow() } }
    CompositionLocalProvider(
        LocalGlassQuality provides if (choices.reduceTransparency) GlassQuality.Solid else LocalGlassQuality.current,
        LocalHaptics provides if (choices.haptics) LocalHaptics.current else silent,
        content = content,
    )
}

private val silent = Haptics { }
