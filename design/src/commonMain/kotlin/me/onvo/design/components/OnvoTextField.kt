package me.onvo.design.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import me.onvo.core.format.apiLength
import me.onvo.design.controls.IconButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.opticallyCentered
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * A labeled text field for forms.
 *
 *     OnvoTextField(
 *         tr("profile.username"), state.name, { onIntent(Intent.Name(it)) },
 *         prefix = "@", error = state.problem, limit = 24, isLatin = true, contentType = ContentType.Username,
 *     )
 *
 * [limit] shows a counter that turns red above it. Longer text is kept, not cut off.
 * [isSecure] hides the text behind dots, with a button to show it.
 * [isLatin] is for names, addresses and passwords, which run left to right in any language.
 * [contentType] lets password managers and the keyboard fill the field in.
 * [onImeAction] runs on the action key of the keyboard; set the key itself in [keyboardOptions].
 */
@Composable
fun OnvoTextField(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    prompt: String = "",
    prefix: String? = null,
    hint: String? = null,
    error: String? = null,
    limit: Int? = null,
    isSecure: Boolean = false,
    isLatin: Boolean = false,
    enabled: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    contentType: ContentType? = null,
    focusRequester: FocusRequester? = null,
    onImeAction: (() -> Unit)? = null,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA), Arrangement.spacedBy(7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            // The field itself carries the label for TalkBack.
            Text(
                label,
                Modifier.weight(1f).clearAndSetSemantics {},
                style = type.meta.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            if (limit != null) CharacterCount(text.apiLength, limit)
        }
        val action =
            remember(onImeAction) {
                if (onImeAction == null) KeyboardActions.Default else KeyboardActions { onImeAction() }
            }
        val options =
            when {
                isSecure -> keyboardOptions.copy(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                else -> keyboardOptions
            }
        FieldBox(
            label,
            text,
            onTextChange,
            prompt,
            prefix,
            error,
            isSecure,
            isLatin,
            enabled,
            minLines,
            maxLines,
            options,
            action,
            contentType,
            focusRequester,
        )
        // One place for both, so the form does not jump when a hint becomes an error.
        val note = error ?: hint
        AnimatedContent(note to (error != null), transitionSpec = { fadeSwap }) { (words, isError) ->
            if (words != null) {
                Hint(
                    words,
                    Modifier.fillMaxWidth().semantics { if (isError) liveRegion = LiveRegionMode.Polite },
                    if (isError) OnvoIcon.Alert else null,
                    if (isError) HintTone.Danger else HintTone.Neutral,
                )
            }
        }
    }
}

@Composable
private fun FieldBox(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    prompt: String,
    prefix: String?,
    error: String?,
    isSecure: Boolean,
    isLatin: Boolean,
    enabled: Boolean,
    minLines: Int,
    maxLines: Int,
    options: KeyboardOptions,
    actions: KeyboardActions,
    contentType: ContentType?,
    focusRequester: FocusRequester?,
) {
    val type = OnvoTheme.type
    val source = remember { MutableInteractionSource() }
    val isFocused by source.collectIsFocusedAsState()
    var isRevealed by rememberSaveable { mutableStateOf(false) }
    // The system takes a picture of the screen for the list of recent apps.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { isRevealed = false }
    val field = rememberFieldText(text)
    val direction = if (isLatin) LayoutDirection.Ltr else LocalLayoutDirection.current
    val isMultiline = maxLines > 1
    val words = type.body.copy(textDirection = if (isLatin) TextDirection.Ltr else TextDirection.Content)
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        BareField(
            field = field,
            onTextChange = onTextChange,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester == null) Modifier else Modifier.focusRequester(focusRequester))
                    .semantics {
                        contentDescription = label
                        if (contentType != null) this.contentType = contentType
                        if (error != null) error(error)
                    },
            enabled = enabled,
            style = words,
            keyboardOptions = options,
            keyboardActions = actions,
            source = source,
            singleLine = !isMultiline,
            minLines = minLines,
            maxLines = maxLines,
            visualTransformation = if (isSecure && !isRevealed) PasswordVisualTransformation() else VisualTransformation.None,
        ) { inner ->
            Row(
                Modifier.fieldSurface(isFocused, error != null).heightIn(min = 52.dp).padding(start = OnvoSpacing.lg),
                verticalAlignment = if (isMultiline) Alignment.Top else Alignment.CenterVertically,
            ) {
                val inset = if (isMultiline) 14.dp else 4.dp
                val lift = if (isMultiline) Modifier else Modifier.opticallyCentered(words, field.value.text.ifEmpty { prompt })
                if (prefix != null) {
                    Text(
                        prefix,
                        Modifier.padding(vertical = inset).padding(end = 1.dp).then(lift),
                        style = words,
                        color = OnvoTheme.colors.textTertiary,
                    )
                }
                Box(Modifier.weight(1f).padding(vertical = inset).then(lift)) {
                    if (field.value.text.isEmpty()) Prompt(prompt, words)
                    inner()
                }
                when {
                    isSecure ->
                        IconButton(
                            if (isRevealed) OnvoIcon.EyeOff else OnvoIcon.Eye,
                            tr(if (isRevealed) "ui.field.hide" else "ui.field.show"),
                            { isRevealed = !isRevealed },
                            Modifier.padding(horizontal = 2.dp),
                        )
                    isFocused && enabled && !isMultiline && field.value.text.isNotEmpty() ->
                        ClearButton({ field.clear()?.let(onTextChange) }, Modifier.padding(end = 4.dp))
                    else -> Spacer(Modifier.width(OnvoSpacing.lg).heightIn(min = OnvoSize.touch))
                }
            }
        }
    }
}

/** What an empty field shows. It cannot be mistaken for text that is there. */
@Composable
internal fun Prompt(
    text: String,
    style: TextStyle,
    maxLines: Int = 1,
) {
    if (text.isEmpty()) return
    Text(
        text,
        style = style.copy(textDirection = TextDirection.Content),
        color = OnvoTheme.colors.textTertiary,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The box of a field: quiet, with a lemon outline while it is in use and a red one when it is wrong. */
@Composable
internal fun Modifier.fieldSurface(
    isFocused: Boolean,
    hasError: Boolean,
): Modifier {
    val colors = OnvoTheme.colors
    val motion = OnvoTheme.motion
    val wanted =
        when {
            hasError -> colors.danger
            isFocused -> colors.ring
            else -> Color.Transparent
        }
    val outline by animateColorAsState(wanted, motion.fade())
    val width by animateDpAsState(if (isFocused) 2.dp else 1.5.dp, motion.control())
    return clip(OnvoShape.xl).background(colors.fill).border(width, outline, OnvoShape.xl)
}
