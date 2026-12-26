package me.onvo.feature.membership.link

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.result.AppResult
import me.onvo.core.state.value
import me.onvo.domain.account.LinkCardStyle
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel

@Immutable
data class LinkCardState(
    val me: Author? = null,
    val hasPlus: Boolean = false,
    /** The card as the server has it. */
    val card: LinkCardStyle? = null,
    val isLoaded: Boolean = false,
    val error: AppError? = null,
    /** Null until something was typed, so that a refresh never replaces a draft. */
    val draft: String? = null,
    val isSaving: Boolean = false,
    val asksToDiscard: Boolean = false,
) {
    val saved: String get() = card?.tagline.orEmpty()
    val tagline: String get() = draft ?: saved
    val text: String get() = tagline.trim()
    val hasChanges: Boolean get() = hasPlus && text != saved.trim()

    /** The server counts the same way. */
    val canSave: Boolean get() = isLoaded && hasChanges && !isSaving && text.length <= LinkCardStyle.TAGLINE_LIMIT

    /** Without a line of their own, people see the bio. Null when there is none either. */
    val line: String? get() = text.takeIf { hasPlus && it.isNotEmpty() } ?: me?.bio?.trim()?.takeIf { it.isNotEmpty() }
}

sealed interface LinkCardIntent {
    data class Type(
        val text: String,
    ) : LinkCardIntent

    data object Save : LinkCardIntent

    data object Reset : LinkCardIntent

    data object Load : LinkCardIntent

    /** Closes, or asks first when something would be lost. */
    data object Close : LinkCardIntent

    data class Discard(
        val confirmed: Boolean,
    ) : LinkCardIntent
}

sealed interface LinkCardEffect {
    data object Saved : LinkCardEffect

    data object Failed : LinkCardEffect

    data object Close : LinkCardEffect
}

/**
 * The line below a member's name when their profile link is shared.
 *
 * The server also keeps a colour that no page draws. It goes back unchanged, because saving
 * replaces the whole card.
 */
class LinkCardViewModel(
    private val preferences: PreferencesRepository,
    private val membership: MembershipRepository,
    session: SessionStore,
) : MviViewModel<LinkCardState, LinkCardIntent, LinkCardEffect>(LinkCardState()) {
    init {
        viewModelScope.launch {
            session.state.collect { now ->
                update { copy(me = now.member?.author, hasPlus = hasPlus || now.member?.permissions?.isPlus == true) }
            }
        }
        viewModelScope.launch {
            membership.status.collect { plan -> plan.value?.let { update { copy(hasPlus = it.tier != null) } } }
        }
        viewModelScope.launch {
            preferences.preferences.collect { all ->
                // While it is on its way the new card counts as a draft, not as saved.
                if (!state.value.isSaving) update { copy(card = all.shown?.card, isLoaded = all.shown != null, error = all.error) }
            }
        }
        load()
    }

    override fun onIntent(intent: LinkCardIntent) {
        when (intent) {
            is LinkCardIntent.Type -> if (!state.value.isSaving) update { copy(draft = intent.text.replace('\n', ' ')) }
            LinkCardIntent.Save ->
                if (state.value.canSave) {
                    val text = state.value.text.ifEmpty { null }
                    val accent =
                        state.value.card
                            ?.accent
                            ?.takeIf(COLOR::matches)
                    save(if (text == null && accent == null) null else LinkCardStyle(accent, text))
                }
            LinkCardIntent.Reset -> if (state.value.card != null && !state.value.isSaving) save(null)
            LinkCardIntent.Load -> load()
            LinkCardIntent.Close ->
                when {
                    state.value.isSaving -> Unit
                    state.value.hasChanges -> update { copy(asksToDiscard = true) }
                    else -> send(LinkCardEffect.Close)
                }
            is LinkCardIntent.Discard -> {
                update { copy(asksToDiscard = false) }
                if (intent.confirmed) send(LinkCardEffect.Close)
            }
        }
    }

    private fun load() {
        viewModelScope.launch { preferences.loadPreferences() }
    }

    private fun save(card: LinkCardStyle?) {
        update { copy(isSaving = true) }
        viewModelScope.launch {
            val answer = preferences.setLinkCard(card)
            when (answer) {
                is AppResult.Success -> {
                    update { copy(isSaving = false, card = card, draft = null) }
                    send(LinkCardEffect.Saved)
                }
                is AppResult.Failure -> {
                    update { copy(isSaving = false) }
                    send(LinkCardEffect.Failed)
                    // The plan may have ended in the meantime.
                    if (answer.error.isForbidden) membership.refresh()
                }
            }
        }
    }

    private companion object {
        /** Old apps may have saved something else, and the server would refuse the whole card for it. */
        val COLOR = Regex("#[0-9A-Fa-f]{6}")
    }
}
