package me.onvo.feature.settings.countries

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.value
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.PreferencesRepository
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.words

@Immutable
data class CountryRuleState(
    val channel: CountryRule.Channel,
    /** What the server has, or is about to have. Null until it is known. */
    val saved: CountryRule? = null,
    /** What was chosen here. A list that is still empty is not a rule yet. */
    val draft: CountryRule? = null,
    val error: AppError? = null,
    /** "My country only" needs one. */
    val hasCountry: Boolean = true,
    val isAdding: Boolean = false,
    val query: String = "",
) {
    val rule: CountryRule? get() = draft ?: saved
    val isFull: Boolean get() = rule.let { it != null && it.countries.size >= CountryRule.MAX_COUNTRIES }
}

sealed interface CountryRuleIntent {
    data object Retry : CountryRuleIntent

    data class Choose(
        val mode: CountryRule.Mode,
    ) : CountryRuleIntent

    data class Toggle(
        val code: String,
    ) : CountryRuleIntent

    data class ShowAdder(
        val isShown: Boolean,
    ) : CountryRuleIntent

    data class Search(
        val query: String,
    ) : CountryRuleIntent

    /** The page goes away or the app does. What was chosen has to go out now. */
    data object Leave : CountryRuleIntent
}

/**
 * From which countries messages may come.
 *
 * @param outside keeps the last change alive when the page closes while it is on its way.
 */
class CountryRuleViewModel(
    channel: CountryRule.Channel,
    private val preferences: PreferencesRepository,
    accounts: AccountRepository,
    private val outside: CoroutineScope,
) : SettingsViewModel<CountryRuleState, CountryRuleIntent>(CountryRuleState(channel)) {
    private var pause: Job? = null
    private var hasUnsent = false

    init {
        combine(preferences.preferences, accounts.account) { now, account -> now to account.value }
            .onEach { (now, account) ->
                update {
                    copy(saved = now.shown?.countries(channel), error = now.error, hasCountry = account == null || account.country != null)
                }
            }.launchIn(viewModelScope)
        load()
    }

    override fun onIntent(intent: CountryRuleIntent) {
        when (intent) {
            CountryRuleIntent.Retry -> load()
            is CountryRuleIntent.Choose -> choose(intent.mode)
            is CountryRuleIntent.Toggle -> toggle(intent.code)
            is CountryRuleIntent.ShowAdder -> update { copy(isAdding = intent.isShown, query = "") }
            is CountryRuleIntent.Search -> update { copy(query = intent.query) }
            CountryRuleIntent.Leave -> flush()
        }
    }

    private fun load() {
        viewModelScope.launch { preferences.loadPreferences() }
    }

    private fun choose(mode: CountryRule.Mode) {
        val rule = state.value.rule ?: return
        if (mode == rule.mode) return
        // The countries stay on the screen when somebody only switches between the two lists.
        val next = CountryRule(mode, rule.countries)
        hasUnsent = true
        update { copy(draft = next, isAdding = mode.usesList && next.countries.isEmpty(), query = "") }
        if (mode.usesList) schedule() else flush()
    }

    private fun toggle(code: String) {
        val rule = state.value.rule ?: return
        val isChosen = code in rule.countries
        if (!isChosen && state.value.isFull) return
        hasUnsent = true
        update { copy(draft = rule.copy(countries = if (isChosen) rule.countries - code else listOf(code) + rule.countries)) }
        schedule()
    }

    /** Several countries in a row are one request. */
    private fun schedule() {
        pause?.cancel()
        pause =
            viewModelScope.launch {
                delay(PAUSE)
                flush()
            }
    }

    private fun flush() {
        val rule = state.value.draft
        if (!hasUnsent || rule == null || !rule.isValid) return
        hasUnsent = false
        val channel = state.value.channel
        outside.launch {
            val result = preferences.setCountries(channel, rule)
            if (result is AppResult.Failure) {
                // Back to what the server has, unless something newer was chosen.
                update { if (draft == rule) copy(draft = null) else this }
                result.error.words("settings.save.error")?.let(::sayFailed)
            }
        }
    }

    private companion object {
        const val PAUSE = 800L
    }
}
