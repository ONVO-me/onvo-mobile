package me.onvo.presentation.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.repository.AccountControls
import me.onvo.domain.repository.LinkCard

data class OgLinkCardUiState(
    val accentHex: String = OgColorHex.DEFAULT_ACCENT,
    val customHexInput: String = OgColorHex.DEFAULT_ACCENT,
    val tagline: String = "",
    val saving: Boolean = false,
    val loaded: Boolean = false,
    val loading: Boolean = false,
) {
    val isCustomHexValid: Boolean get() = OgColorHex.normalize(customHexInput) != null
}

sealed interface OgLinkCardEffect {
    data object Saved : OgLinkCardEffect

    data class Error(val error: AppError) : OgLinkCardEffect
}

/**
 * ViewModel for `OgLinkCardRoot` (ports iOS `OGLinkCardEditor.swift`, now exposed under Plus).
 *
 * Uses [OgColorHex] to clamp floating-point RGB channels into sRGB `#RRGGBB` before `PUT settings/og`
 * (fixes iOS bug #26: wide-gamut Display P3 colors produced invalid hex strings).
 */
class OgLinkCardViewModel(
    private val accountControls: AccountControls,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(OgLinkCardUiState())
    val state: StateFlow<OgLinkCardUiState> = _state.asStateFlow()

    private val _effect = Channel<OgLinkCardEffect>(Channel.BUFFERED)
    val effect: Flow<OgLinkCardEffect> = _effect.receiveAsFlow()

    fun load() {
        val current = _state.value
        if (current.loaded || current.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.linkCard() }
            when (result) {
                is AppResult.Success -> {
                    val accent = OgColorHex.normalize(result.value.accent) ?: OgColorHex.DEFAULT_ACCENT
                    _state.update {
                        it.copy(
                            accentHex = accent,
                            customHexInput = accent,
                            tagline = result.value.tagline,
                            loaded = true,
                            loading = false,
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(loaded = true, loading = false) }
                }
            }
        }
    }

    fun selectSwatch(hex: String) {
        val normalized = OgColorHex.normalize(hex) ?: return
        _state.update { it.copy(accentHex = normalized, customHexInput = normalized) }
    }

    fun selectFloatRgb(
        red: Float,
        green: Float,
        blue: Float,
    ) {
        val clamped = OgColorHex.fromFloatRgb(red, green, blue)
        _state.update { it.copy(accentHex = clamped, customHexInput = clamped) }
    }

    fun onCustomHexChanged(raw: String) {
        val normalized = OgColorHex.normalize(raw)
        _state.update { state ->
            state.copy(
                customHexInput = raw,
                accentHex = normalized ?: state.accentHex,
            )
        }
    }

    fun onTaglineChanged(value: String) {
        _state.update { it.copy(tagline = value) }
    }

    fun resetToDefault() {
        _state.update {
            it.copy(
                accentHex = OgColorHex.DEFAULT_ACCENT,
                customHexInput = OgColorHex.DEFAULT_ACCENT,
                tagline = "",
            )
        }
    }

    fun save() {
        val current = _state.value
        if (current.saving) return
        val accent = OgColorHex.normalize(current.accentHex) ?: OgColorHex.DEFAULT_ACCENT
        val tagline = current.tagline.trim()
        _state.update { it.copy(saving = true, accentHex = accent, customHexInput = accent) }
        viewModelScope.launch {
            val result =
                withContext(dispatchers.io) {
                    accountControls.saveLinkCard(LinkCard(accent = accent, tagline = tagline))
                }
            when (result) {
                is AppResult.Success -> {
                    _state.update { it.copy(saving = false, tagline = tagline) }
                    _effect.send(OgLinkCardEffect.Saved)
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(saving = false) }
                    _effect.send(OgLinkCardEffect.Error(result.error))
                }
            }
        }
    }
}
