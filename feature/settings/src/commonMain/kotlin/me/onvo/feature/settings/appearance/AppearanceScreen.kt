package me.onvo.feature.settings.appearance

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.ToggleRow
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.settings.Autoplay
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.SettingsSystem
import me.onvo.feature.settings.common.setting
import me.onvo.navigation.LocalNavigator
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AppearanceRoot(
    model: AppearanceViewModel = koinViewModel(),
    system: SettingsSystem = koinInject(),
) {
    val state by model.state.collectAsStateWithLifecycle()
    SettingsEffects(model.effects)
    AppearanceScreen(state, model::onIntent, { system.openTextSize() }, LocalNavigator.current::back)
}

/** How ONVO looks, speaks, feels and loads. */
@Composable
fun AppearanceScreen(
    state: AppearanceState,
    onIntent: (AppearanceIntent) -> Unit,
    onOpenTextSize: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage(tr("settings.home.appearance"), onBack) {
        Themes(state.theme) { onIntent(AppearanceIntent.SetTheme(it)) }
        Languages(state) { onIntent(AppearanceIntent.SetLanguage(it)) }
        GroupedSection(title = tr("settings.look.display")) {
            ActionRow(
                title = tr("settings.look.textSize"),
                onClick = onOpenTextSize,
                modifier = Modifier.setting("settings.look.textSize"),
                detail = tr("settings.look.textSizeText"),
                icon = OnvoIcon.Text,
                accessory = RowAccessory.External,
            )
            ToggleRow(
                title = tr("settings.look.transparency"),
                isOn = state.device.reduceTransparency,
                onChange = { onIntent(AppearanceIntent.ReduceTransparency(it)) },
                modifier = Modifier.setting("settings.look.transparency"),
                detail = tr("settings.look.transparencyText"),
                icon = OnvoIcon.Layers,
            )
            ToggleRow(
                title = tr("settings.look.haptics"),
                isOn = state.device.haptics,
                onChange = { onIntent(AppearanceIntent.SetHaptics(it)) },
                modifier = Modifier.setting("settings.look.haptics"),
                icon = OnvoIcon.Waveform,
            )
        }
        GroupedSection(title = tr("settings.media.title"), footer = tr("settings.look.device")) {
            AutoplayRow(state.device.autoplay) { onIntent(AppearanceIntent.SetAutoplay(it)) }
            ToggleRow(
                title = tr("settings.media.dataSaver"),
                isOn = state.device.dataSaver,
                onChange = { onIntent(AppearanceIntent.SaveData(it)) },
                modifier = Modifier.setting("settings.media.dataSaver"),
                detail = tr("settings.media.dataSaverText"),
                icon = OnvoIcon.Download,
            )
        }
    }
}

@Composable
private fun Themes(
    chosen: ThemePreference,
    onChoose: (ThemePreference) -> Unit,
) {
    Column(Modifier.setting("appearance.theme"), Arrangement.spacedBy(OnvoSpacing.md)) {
        Text(tr("appearance.theme"), Modifier.semantics { heading() }, style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
        val choices = listOf(ThemePreference.Light, ThemePreference.Dark, ThemePreference.System)
        // Side by side only while the names fit under the pictures.
        if (isLargeText()) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
                for (theme in choices) ThemeCard(theme, theme == chosen, Modifier.widthIn(max = 420.dp)) { onChoose(theme) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                for (theme in choices) ThemeCard(theme, theme == chosen, Modifier.weight(1f)) { onChoose(theme) }
            }
        }
    }
}

@Composable
private fun ThemeCard(
    theme: ThemePreference,
    isOn: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val name = tr(theme.key)
    val edge by animateColorAsState(if (isOn) colors.accent else colors.hairline)
    Column(
        modifier
            .pressable(onClick, role = Role.RadioButton, haptic = Haptic.Select)
            .semantics {
                contentDescription = name
                selected = isOn
            },
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterHorizontally,
    ) {
        ThemePreview(theme, edge, if (isOn) 2.5.dp else 1.dp)
        Row(
            Modifier.clearAndSetSemantics {},
            Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            Alignment.CenterVertically,
        ) {
            if (isOn) Icon(OnvoIcon.CheckCircle, null, size = 16.dp, isSolid = true, tint = colors.accent)
            Label(name, Modifier.weight(1f, fill = false), color = if (isOn) colors.text else colors.textSecondary)
        }
    }
}

private val ThemePreference.key: String
    get() =
        when (this) {
            ThemePreference.Light -> "appearance.light"
            ThemePreference.Dark -> "appearance.dark"
            ThemePreference.System -> "appearance.system"
        }

/** Every language stands in its own words, so nobody gets lost in a wrong one. */
@Composable
private fun Languages(
    state: AppearanceState,
    onChoose: (LanguagePreference) -> Unit,
) {
    @Composable
    fun row(
        language: LanguagePreference,
        title: String,
        detail: String? = null,
    ) = ActionRow(
        title = title,
        onClick = { onChoose(language) },
        detail = detail,
        accessory = if (state.language == language) RowAccessory.Check else RowAccessory.None,
    )
    GroupedSection(Modifier.setting("appearance.language"), title = tr("appearance.language"), footer = tr("settings.look.languageText")) {
        val device = if (state.deviceLanguage == LanguagePreference.Arabic) ARABIC else ENGLISH
        row(LanguagePreference.System, tr("settings.look.deviceLanguage"), device)
        row(LanguagePreference.English, ENGLISH)
        row(LanguagePreference.Arabic, ARABIC)
    }
}

@Composable
private fun AutoplayRow(
    chosen: Autoplay,
    onChoose: (Autoplay) -> Unit,
) {
    var isChoosing by remember { mutableStateOf(false) }
    Box {
        ActionRow(
            title = tr("settings.media.autoplay"),
            onClick = { isChoosing = true },
            modifier = Modifier.setting("settings.media.autoplay"),
            icon = OnvoIcon.PlayCircle,
            value = tr(chosen.key),
            accessory = RowAccessory.Chevron,
        )
        Box(Modifier.align(Alignment.CenterEnd).widthIn(min = 72.dp)) {
            OnvoMenu(
                isOpen = isChoosing,
                onDismiss = { isChoosing = false },
                items = Autoplay.entries.map { choice -> MenuEntry(tr(choice.key), isChecked = choice == chosen) { onChoose(choice) } },
            )
        }
    }
}

private val Autoplay.key: String
    get() =
        when (this) {
            Autoplay.Always -> "settings.media.autoplay.always"
            Autoplay.Wifi -> "settings.media.autoplay.wifi"
            Autoplay.Never -> "settings.media.autoplay.never"
        }

private const val ENGLISH = "English"
private const val ARABIC = "العربية"
