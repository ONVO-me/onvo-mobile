package me.onvo.shared.people.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.error.isOffline
import me.onvo.core.error.isTemporary
import me.onvo.core.error.text
import me.onvo.core.text.Strings
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.reports.ReportReason
import me.onvo.domain.reports.ReportsRepository
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The inside of a sheet that reports a post, a message, a story, a person, a game, a reply or a room.
 * It closes its sheet by itself.
 *
 * @param author who made it. Blocking them is offered with the report.
 * @param onGone what is reported was deleted meanwhile. Whoever lists it takes it away and says so.
 */
@Composable
fun ColumnScope.ReportContent(
    subject: ReportSubject,
    author: Author? = null,
    onSent: () -> Unit = {},
    onGone: (() -> Unit)? = null,
) {
    val model = koinViewModel<ReportViewModel>(key = "report-$subject") { parametersOf(subject, author) }
    val state by model.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val navigator = LocalNavigator.current
    val dismiss = LocalSheetDismiss.current ?: navigator::dismiss
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is ReportEffect.Sent -> {
                    haptics.success()
                    val blocked = effect.blocked
                    toasts.success(
                        if (blocked == null) {
                            Strings.text("report.success")
                        } else {
                            Strings.text("report.success.blocked", "username" to blocked.username)
                        },
                    )
                    onSent()
                    dismiss()
                }
                ReportEffect.Gone -> {
                    if (onGone != null) onGone() else toasts.info(Strings.text("report.gone"))
                    dismiss()
                }
                is ReportEffect.Failed -> {
                    haptics.failure()
                    val isKnown = effect.error.isTemporary || effect.error.isOffline
                    toasts.error(if (isKnown) effect.error.text() else Strings.text("report.error"))
                }
            }
        }
    }
    ReportForm(state, model::onIntent)
}

@Composable
fun ColumnScope.ReportForm(
    state: ReportState,
    onIntent: (ReportIntent) -> Unit,
) {
    val isEnabled = !state.isSending
    SheetHeader(tr(state.subject.titleKey))
    Column(
        Modifier
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .align(Alignment.CenterHorizontally)
            .widthIn(max = OnvoSize.readable)
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        Text(tr("report.subtitle"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout)
        if (state.actionsFailed) {
            InfoNote(
                tr("error.hint"),
                icon = OnvoIcon.Alert,
                tone = NoteTone.Warning,
                actionTitle = tr("timeline.retry"),
                onAction = { onIntent(ReportIntent.RetryActions) },
            )
        }
        GroupedSection(title = tr("report.reason.label"), isRaised = true) {
            for (reason in ReportReason.entries) {
                val action = state.actions[reason.wire]
                ActionRow(
                    title = tr("report.reason.${reason.wire}"),
                    detail = action?.let { actionLabel(it) },
                    onClick = { onIntent(ReportIntent.Choose(reason)) },
                    accessory = if (reason == state.reason) RowAccessory.Check else RowAccessory.None,
                    enabled = isEnabled,
                )
            }
        }
        OnvoTextField(
            text = state.note,
            onTextChange = { onIntent(ReportIntent.Write(it)) },
            label = tr("report.notePlaceholder"),
            limit = ReportsRepository.MAX_NOTE,
            minLines = 3,
            maxLines = 6,
            enabled = isEnabled,
        )
        val author = state.author
        if (author != null) {
            GroupedSection(isRaised = true) {
                ToggleRow(
                    title = tr("report.block.title", "username" to author.username),
                    detail = tr("report.block.text"),
                    isOn = state.blocks,
                    onChange = { onIntent(ReportIntent.Block(it)) },
                    enabled = isEnabled,
                )
            }
        }
    }
    val confirmLabel = state.selectedAction?.let { actionLabel(it) } ?: tr("report.submit")
    OnvoButton(
        title = if (state.isSending) tr("report.submitting") else confirmLabel,
        onClick = { onIntent(ReportIntent.Submit) },
        modifier =
            Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = OnvoSize.readable)
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        size = ButtonSize.Large,
        fullWidth = true,
        isLoading = state.isSending,
        enabled = state.canSend,
    )
    if (state.isAsking) {
        ConfirmDialog(
            title = tr("report.person.title"),
            message = tr("report.person.text"),
            confirmTitle = confirmLabel,
            onConfirm = { onIntent(ReportIntent.Confirm) },
            onDismiss = { onIntent(ReportIntent.StopAsking) },
            isDestructive = true,
        )
    }
}

@Composable
private fun actionLabel(action: String): String =
    when (action.lowercase()) {
        "limit" -> tr("report.action.limit")
        "suspend" -> tr("report.action.suspend")
        "review" -> tr("report.action.review")
        else -> tr("report.submit")
    }

/** [ReportContent] for a sheet that the shell shows. */
@Composable
fun ReportSheet(
    subject: ReportSubject,
    author: Author? = null,
) = Column(Modifier.fillMaxWidth()) { ReportContent(subject, author) }
