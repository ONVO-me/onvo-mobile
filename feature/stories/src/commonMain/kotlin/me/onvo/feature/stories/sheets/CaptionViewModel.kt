package me.onvo.feature.stories.sheets

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryCaption
import me.onvo.domain.stories.words
import me.onvo.mvi.MviViewModel

@Immutable
data class CaptionState(
    val saved: String = "",
    /** The address of a game at the end of the caption. It stays where it is. */
    val link: String? = null,
    val text: String = saved,
    val isSaving: Boolean = false,
    val hasFailed: Boolean = false,
    val asksToDiscard: Boolean = false,
) {
    val left: Int get() = StoryCaption.left(text, link)
    val hasChanged: Boolean get() = text.trim() != saved
    val canSave: Boolean get() = hasChanged && left >= 0 && !isSaving
}

sealed interface CaptionIntent {
    data class Write(
        val text: String,
    ) : CaptionIntent

    data object Save : CaptionIntent

    data object Close : CaptionIntent

    data object KeepEditing : CaptionIntent

    data object Discard : CaptionIntent
}

sealed interface CaptionEffect {
    data class Close(
        val isSaved: Boolean,
    ) : CaptionEffect

    data object Failed : CaptionEffect
}

/** Changes the words of the own story. */
class CaptionViewModel(
    private val story: Story,
    private val stories: StoriesRepository,
) : MviViewModel<CaptionState, CaptionIntent, CaptionEffect>(CaptionState(story.words.text, story.words.link)) {
    override fun onIntent(intent: CaptionIntent) {
        when (intent) {
            is CaptionIntent.Write -> update { copy(text = intent.text, hasFailed = false) }
            CaptionIntent.Save -> save()
            CaptionIntent.Close ->
                when {
                    state.value.isSaving -> Unit
                    state.value.hasChanged -> update { copy(asksToDiscard = true) }
                    else -> send(CaptionEffect.Close(isSaved = false))
                }
            CaptionIntent.KeepEditing -> update { copy(asksToDiscard = false) }
            CaptionIntent.Discard -> {
                update { copy(asksToDiscard = false) }
                send(CaptionEffect.Close(isSaved = false))
            }
        }
    }

    private fun save() {
        val now = state.value
        if (!now.canSave) return
        update { copy(isSaving = true, hasFailed = false) }
        viewModelScope.launch {
            val answer = stories.setCaption(story.id, StoryCaption.joined(now.text, now.link))
            update { copy(isSaving = false, hasFailed = answer is AppResult.Failure) }
            send(if (answer is AppResult.Success) CaptionEffect.Close(isSaved = true) else CaptionEffect.Failed)
        }
    }
}
