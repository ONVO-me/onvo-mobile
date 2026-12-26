package me.onvo.feature.profile.edit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.feature.profile.edit.EditProfileContract.Intent
import me.onvo.feature.profile.edit.EditProfileContract.State

/** What leads out of the editor. */
class EditDoors(
    val onClose: () -> Unit = {},
    val onPickPhoto: () -> Unit = {},
    /** Null without a camera. */
    val onTakePhoto: (() -> Unit)? = null,
    val onPickCover: () -> Unit = {},
    val onPreview: () -> Unit = {},
    val onCountry: () -> Unit = {},
    /** The address that a username leads to. */
    val publicUrl: (username: String) -> String = { "https://onvo.me/$it" },
)

@Composable
internal fun EditProfileScreen(
    state: State,
    onIntent: (Intent) -> Unit,
    doors: EditDoors,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        SheetHeader(
            title = tr("profile.editShort"),
            onClose = doors.onClose,
            trailing = {
                OnvoButton(
                    tr("editProfile.saveShort"),
                    { onIntent(Intent.Save) },
                    size = ButtonSize.Small,
                    isLoading = state.isSaving,
                    enabled = state.canSave || state.isSaving,
                )
            },
        )
        val draft = state.draft
        when {
            draft != null -> Form(state, draft, onIntent, doors)
            state.loadError != null -> LoadFailure(state.loadError) { onIntent(Intent.Load) }
            else -> EditorSkeleton()
        }
    }
}

@Composable
private fun Form(
    state: State,
    draft: ProfileDraft,
    onIntent: (Intent) -> Unit,
    doors: EditDoors,
) {
    Box(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth().padding(bottom = OnvoSpacing.xxl)) {
            EditorCover(state, draft, onIntent, doors)
            Column(
                Modifier.padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.section),
            ) {
                AnimatedVisibility(state.saveFailed) {
                    InfoNote(tr("settings.profileForm.saveError"), icon = OnvoIcon.Alert, tone = NoteTone.Danger)
                }
                EditorFields(state, draft, doors.publicUrl, onIntent)
                EditorLinks(draft, onIntent)
                EditorDisplay(draft, onIntent, doors.onCountry)
                if (state.isCreator) EditorBadge(draft, state.account?.avatarUrl, onIntent)
                EditorInterests(draft, onIntent)
                EditorSkins(draft.skin, canPreview = !state.hasChanges, doors.onPreview) { onIntent(Intent.Skin(it)) }
            }
        }
    }
}

@Composable
private fun LoadFailure(
    error: AppError,
    onRetry: () -> Unit,
) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    EmptyState(
        tr("editProfile.loadError"),
        art = if (error.isOffline) EmptyArt.Offline else EmptyArt.Broken,
        message = tr("error.hint"),
    ) {
        OnvoButton(tr("timeline.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
    }
}

@Composable
private fun EditorSkeleton() {
    Column(Modifier.fillMaxWidth().skeleton(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        SkeletonBox(Modifier.fillMaxWidth().height(150.dp), radius = 0.dp)
        Column(Modifier.padding(horizontal = OnvoSpacing.page), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
            SkeletonCircle(size = 86.dp)
            repeat(3) {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                    SkeletonLine(width = 96.dp)
                    SkeletonBox(Modifier.fillMaxWidth().height(52.dp))
                }
            }
        }
    }
}
