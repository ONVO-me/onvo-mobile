package me.onvo.shared.posts.sheets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.error.text
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.PostsRepository
import me.onvo.shared.posts.postServices
import me.onvo.shared.posts.text.directed

/** What an edited text may still become. */
internal data class PostEdit(
    val original: String,
    val text: String,
) {
    val left: Int get() = PostDraft.MAX_LENGTH - text.trim().length
    val hasChanged: Boolean get() = text.trim() != original.trim()
    val canSave: Boolean get() = hasChanged && text.isNotBlank() && left >= 0
}

/** Changes the text of an own post or reply. Attachment, audience and topic stay as they are. */
@Composable
fun EditPostSheet(
    post: Post,
    onDismiss: () -> Unit,
) {
    val services = postServices() ?: return
    val scope = rememberCoroutineScope()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val original = post.body.orEmpty()
    var text by rememberSaveable(post.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(original, TextRange(original.length)))
    }
    var isSaving by remember { mutableStateOf(false) }
    var asks by remember { mutableStateOf(false) }
    val edit = PostEdit(original, text.text)
    val close: () -> Unit = {
        if (edit.hasChanged && !isSaving) {
            asks = true
        } else if (!isSaving) {
            onDismiss()
        }
    }

    fun save() {
        isSaving = true
        scope.launch {
            when (val result = services.posts.edit(post.id, edit.text.trim())) {
                is AppResult.Success -> {
                    haptics.success()
                    toasts.success(Strings.text("postMenu.edited"))
                    onDismiss()
                }
                is AppResult.Failure -> {
                    isSaving = false
                    haptics.failure()
                    if (result.error.isNotFound) {
                        toasts.error(Strings.text("notif.unavailable"))
                        services.posts.announceGone(post)
                        onDismiss()
                    } else {
                        // Saving the same text twice changes nothing, so trying again is safe.
                        toasts.error(result.error.text())
                    }
                }
            }
        }
    }
    OnvoSheet(close, SheetStyle.Tall) {
        SheetHeader(
            tr(if (post.isComment) "feed.menu.editReply" else "postMenu.edit"),
            onClose = close,
            trailing = {
                OnvoButton(tr("settings.account.save"), ::save, size = ButtonSize.Small, isLoading = isSaving, enabled = edit.canSave)
            },
        )
        EditField(text, { text = it }, edit, isEnabled = !isSaving)
    }
    if (asks) {
        ConfirmDialog(
            title = tr("editProfile.discard.title"),
            message = null,
            confirmTitle = tr("editProfile.discard.action"),
            cancelTitle = tr("editProfile.discard.keep"),
            onConfirm = onDismiss,
            onDismiss = { asks = false },
            isDestructive = true,
        )
    }
}

@Composable
internal fun EditField(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    edit: PostEdit,
    isEnabled: Boolean,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val prompt = tr("compose.placeholder")
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp)
                    .focusRequester(focus)
                    .semantics { contentDescription = prompt },
            enabled = isEnabled,
            textStyle =
                OnvoTheme.type.body
                    .directed(value.text)
                    .copy(color = OnvoTheme.colors.text),
            cursorBrush = SolidColor(OnvoTheme.colors.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        SpaceLeft(edit.left)
    }
}

/** Says how much fits, but only when it matters. */
@Composable
fun SpaceLeft(left: Int) {
    if (left > NEAR) return
    Text(
        if (left >= 0) trPlural("feed.composer.left", left) else trPlural("feed.composer.over", -left),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = OnvoTheme.type.meta,
        color = if (left >= 0) OnvoTheme.colors.textSecondary else OnvoTheme.colors.danger,
    )
}

private const val NEAR = 200

/** The post is not there any more, so it leaves every list. */
private fun PostsRepository.announceGone(post: Post) {
    val postId = post.postId ?: return
    announce(if (post.isComment) PostChange.RemovedReply(post.id, postId) else PostChange.Removed(postId))
}
