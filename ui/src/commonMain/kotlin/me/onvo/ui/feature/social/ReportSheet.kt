@file:OptIn(ExperimentalMaterial3Api::class)

package me.onvo.ui.feature.social

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import me.onvo.domain.repository.ReportTarget
import me.onvo.presentation.feature.social.ReportReason
import me.onvo.presentation.feature.social.ReportSheetContract
import me.onvo.presentation.feature.social.ReportSheetViewModel
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ReportSheet(
    target: ReportTarget,
    targetId: String,
    onDismiss: () -> Unit,
    viewModel: ReportSheetViewModel = koinViewModel(key = "report:${target.wire}:$targetId"),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = false)

    LaunchedEffect(target, targetId) {
        viewModel.onIntent(ReportSheetContract.Intent.Reset)
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            ReportSheetContract.Effect.Submitted -> {
                ToastCenter.success(trNow("report.success"))
                onDismiss()
            }
            is ReportSheetContract.Effect.Failed -> {
                ToastCenter.error(trNow("report.error"))
            }
        }
    }

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemGroupedBackground,
        contentColor = OnvoColor.label,
    ) {
        ReportSheetContent(
            state = state,
            onCancel = onDismiss,
            onSelectReason = { viewModel.onIntent(ReportSheetContract.Intent.ReasonSelected(it)) },
            onNoteChange = { viewModel.onIntent(ReportSheetContract.Intent.NoteChanged(it)) },
            onSubmit = { viewModel.onIntent(ReportSheetContract.Intent.Submit(target, targetId)) },
        )
    }
}

@Composable
private fun ReportSheetContent(
    state: ReportSheetContract.State,
    onCancel: () -> Unit,
    onSelectReason: (ReportReason) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onCancel,
                enabled = !state.isSubmitting,
            ) {
                Text(
                    text = tr("report.cancel"),
                    style = OnvoFont.body,
                    color = OnvoColor.brand,
                )
            }
            Text(
                text = tr("report.title"),
                style = OnvoFont.headline,
                color = OnvoColor.label,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onSubmit,
                enabled = !state.isSubmitting,
            ) {
                Text(
                    text = tr(if (state.isSubmitting) "report.submitting" else "report.submit"),
                    style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                    color = if (state.isSubmitting) OnvoColor.tertiaryLabel else OnvoColor.brand,
                )
            }
        }

        HorizontalDivider(color = OnvoColor.separator, thickness = 0.5.dp)

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                Text(
                    text = tr("report.subtitle"),
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                    modifier = Modifier.padding(horizontal = OnvoSpacing.xs),
                )
                Surface(
                    shape = RoundedCornerShape(OnvoRadius.lg),
                    color = OnvoColor.secondarySystemGroupedBackground,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ReportReason.entries.forEachIndexed { index, reason ->
                            val selected = state.reason == reason
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .selectable(
                                            selected = selected,
                                            enabled = !state.isSubmitting,
                                            role = Role.RadioButton,
                                            onClick = { onSelectReason(reason) },
                                        ).padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tr(reason.labelKey),
                                    style = OnvoFont.body,
                                    color = OnvoColor.label,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = OnvoColor.brand,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            if (index < ReportReason.entries.lastIndex) {
                                HorizontalDivider(
                                    color = OnvoColor.separator,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(start = OnvoSpacing.lg),
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(OnvoRadius.lg),
                color = OnvoColor.secondarySystemGroupedBackground,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 88.dp)
                            .padding(OnvoSpacing.md),
                ) {
                    if (state.note.isEmpty()) {
                        Text(
                            text = tr("report.notePlaceholder"),
                            style = OnvoFont.body,
                            color = OnvoColor.placeholderText,
                        )
                    }
                    BasicTextField(
                        value = state.note,
                        onValueChange = onNoteChange,
                        enabled = !state.isSubmitting,
                        textStyle = OnvoFont.body.copy(color = OnvoColor.label).autoDirection(),
                        cursorBrush = SolidColor(OnvoColor.brand),
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
