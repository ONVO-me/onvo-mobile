package me.onvo.feature.settings.countries

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoCountry
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.CountryFlag
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.account.CountryRule
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.SettingsSkeleton
import me.onvo.navigation.AppLink.SettingsSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun CountryRuleRoot(channel: CountryRule.Channel) {
    val model = koinViewModel<CountryRuleViewModel>(key = "countries-${channel.wire}") { parametersOf(channel) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    SettingsEffects(model.effects)
    // A choice that still waits goes out now.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.onIntent(CountryRuleIntent.Leave) }
    DisposableEffect(model) { onDispose { model.onIntent(CountryRuleIntent.Leave) } }
    CountryRuleScreen(
        state = state,
        onIntent = model::onIntent,
        onOpenAccount = { navigator.open(Route.Settings(SettingsSection.Account, "settings.account.country")) },
        onBack = navigator::back,
    )
}

/** From which countries messages may come. */
@Composable
fun CountryRuleScreen(
    state: CountryRuleState,
    onIntent: (CountryRuleIntent) -> Unit,
    onOpenAccount: () -> Unit,
    onBack: () -> Unit,
) {
    val haptics = rememberHaptics()
    val title = if (state.channel == CountryRule.Channel.Direct) "settings.privacy.direct" else "settings.privacy.questions"
    SettingsPage(tr(title), onBack) {
        val rule = state.rule
        when {
            rule != null -> {
                GroupedSection(
                    footer =
                        tr(
                            if (rule.mode ==
                                CountryRule.Mode.All
                            ) {
                                "settings.country.allText"
                            } else {
                                "settings.country.unknown"
                            },
                        ),
                ) {
                    for (mode in CountryRule.Mode.entries) {
                        ActionRow(
                            title = tr("settings.country.${mode.wire}"),
                            onClick = {
                                haptics.select()
                                onIntent(CountryRuleIntent.Choose(mode))
                            },
                            accessory = if (mode == rule.mode) RowAccessory.Check else RowAccessory.None,
                        )
                    }
                }
                if (rule.mode == CountryRule.Mode.Same && !state.hasCountry) {
                    InfoNote(
                        text = tr("settings.country.noneSet"),
                        icon = OnvoIcon.Globe,
                        tone = NoteTone.Warning,
                        actionTitle = tr("settings.home.signIn"),
                        onAction = onOpenAccount,
                    )
                }
                if (rule.mode.usesList) Chosen(rule.countries, state.isFull, onIntent)
            }
            state.error != null ->
                ErrorState(
                    state.error,
                    onRetry = { onIntent(CountryRuleIntent.Retry) },
                    message = tr("settings.home.error"),
                )
            else -> SettingsSkeleton(5)
        }
    }
    if (state.isAdding && state.rule != null) CountryAdder(state, state.rule?.countries.orEmpty(), onIntent)
}

@Composable
private fun Chosen(
    countries: List<String>,
    isFull: Boolean,
    onIntent: (CountryRuleIntent) -> Unit,
) = GroupedSection(Modifier.animateContentSize(), title = tr("settings.country.selected")) {
    if (countries.isEmpty()) {
        Hint(tr("settings.country.pickOne"), Modifier.padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm), OnvoIcon.Info)
    }
    for (code in countries) {
        key(code) {
            val name = OnvoCountry.byCode[code]?.name(LocalLanguage.current) ?: OnvoFormat.leftToRight(code)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OnvoRow(name, Modifier.weight(1f), leading = { CountryFlag(code) })
                IconButton(
                    icon = OnvoIcon.Close,
                    label = tr("settings.country.remove", "country" to name),
                    onClick = { onIntent(CountryRuleIntent.Toggle(code)) },
                    modifier = Modifier.padding(end = OnvoSpacing.sm),
                )
            }
        }
    }
    ActionRow(tr("settings.country.add"), { onIntent(CountryRuleIntent.ShowAdder(true)) }, icon = OnvoIcon.Plus, enabled = !isFull)
}

/** Every country with a check mark. Several can be chosen in one go. */
@Composable
private fun CountryAdder(
    state: CountryRuleState,
    chosen: List<String>,
    onIntent: (CountryRuleIntent) -> Unit,
) {
    val language = LocalLanguage.current
    val haptics = rememberHaptics()
    val found = remember(state.query, language) { OnvoCountry.matching(state.query, language) }
    val list = rememberLazyListState()
    LaunchedEffect(state.query) { list.scrollToItem(0) }
    OnvoSheet({ onIntent(CountryRuleIntent.ShowAdder(false)) }, SheetStyle.Tall) {
        SheetHeader(
            title = tr("settings.country.add"),
            subtitle = if (chosen.isEmpty()) null else trPlural("settings.privacy.countries", chosen.size),
        )
        SearchField(
            text = state.query,
            onTextChange = { onIntent(CountryRuleIntent.Search(it)) },
            prompt = tr("settings.country.search"),
            modifier = Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
        )
        if (found.isEmpty()) {
            EmptyState(tr("settings.country.noResults"), Modifier.fillMaxWidth(), icon = OnvoIcon.Search)
        }
        LazyColumn(Modifier.weight(1f), list) {
            items(found, key = { it.id }) { country ->
                val isChosen = country.id in chosen
                ActionRow(
                    title = country.name(language),
                    onClick = {
                        haptics.select()
                        onIntent(CountryRuleIntent.Toggle(country.id))
                    },
                    accessory = if (isChosen) RowAccessory.Check else RowAccessory.None,
                    enabled = isChosen || !state.isFull,
                    leading = { CountryFlag(country.id) },
                )
            }
        }
    }
}
