package me.onvo.feature.studio.importing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hairline
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.upload.CheckedGame
import me.onvo.upload.GameSourceKind
import me.onvo.upload.ImportProblem
import me.onvo.upload.ImportRefusal

/** Opens the pickers of the system. */
class FilePicking(
    /** One file, several files or a ZIP. */
    val onFiles: () -> Unit = {},
    val onFolder: () -> Unit = {},
)

/** The top of the import: a place for the files, then what is in them. */
@Composable
internal fun ImportStage(
    files: ImportState.Files,
    picking: FilePicking,
    onIntent: (ImportIntent) -> Unit,
) {
    when (files) {
        ImportState.Files.None -> Empty(picking)
        ImportState.Files.Checking -> Checking()
        is ImportState.Files.Ready -> Checked(files.game, picking) { onIntent(ImportIntent.RemoveFiles) }
        is ImportState.Files.Refused ->
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
                Refused(files, picking)
                Choices(files.refusal) { onIntent(ImportIntent.UseEntry(it)) }
            }
    }
}

@Composable
private fun Empty(picking: FilePicking) {
    Stage {
        Mark(OnvoIcon.DocumentZip)
        Text(
            tr("studio.upload.limits", "size" to limitText()),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Pickers(picking, isAgain = false)
    }
}

@Composable
private fun Refused(
    files: ImportState.Files.Refused,
    picking: FilePicking,
) {
    val refusal = files.refusal
    val colors = OnvoTheme.colors
    Stage {
        Mark(OnvoIcon.Alert, isProblem = true)
        Column(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
            Arrangement.spacedBy(OnvoSpacing.xs),
            Alignment.CenterHorizontally,
        ) {
            if (files.fileName.isNotEmpty()) FileName(files.fileName)
            Text(
                tr(refusal.problem.textKey, "size" to limitText()),
                style = OnvoTheme.type.callout,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            val (count, bytes) = refusal.files to refusal.bytes
            if (refusal.problem == ImportProblem.TooLarge && count != null && bytes != null) {
                Text(foundText(count, bytes), style = OnvoTheme.type.label, color = colors.danger, textAlign = TextAlign.Center)
            }
        }
        if (refusal.names.isNotEmpty()) Names(refusal.names)
        Pickers(picking, isAgain = true)
    }
}

/** The names that are in the way, so that nobody has to search for them. */
@Composable
private fun Names(names: List<String>) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                OnvoTheme.colors.fill,
                OnvoShape.xl,
            ).padding(OnvoSpacing.md)
            .semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(OnvoSpacing.xs),
    ) {
        Text(tr("studio.android.upload.names"), style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary)
        for (name in names) {
            Text(
                OnvoFormat.leftToRight(name),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
    }
}

@Composable
private fun foundText(
    files: Int,
    bytes: Long,
): String = tr("studio.android.upload.found", "files" to files, "size" to sizeText(bytes))

/** Several pages could start the game. One tap solves it. */
@Composable
private fun Choices(
    refusal: ImportRefusal,
    onChoose: (String) -> Unit,
) {
    if (refusal.choices.isEmpty()) return
    GroupedSection(
        title = tr("studio.android.upload.entry.title"),
        footer = tr("studio.android.upload.entry.body"),
        isRaised = true,
    ) {
        for (choice in refusal.choices) {
            ActionRow(
                OnvoFormat.leftToRight(choice.path),
                { onChoose(choice.path) },
                detail = foundText(choice.files, choice.bytes),
                icon = OnvoIcon.Document,
                accessory = RowAccessory.Chevron,
            )
        }
    }
}

@Composable
private fun Checking() {
    Stage {
        Box(Modifier.size(76.dp), Alignment.Center) { Spinner(size = 36.dp, color = OnvoTheme.colors.accent) }
        Text(
            tr("studio.upload.checking"),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = OnvoTheme.type.headline,
            color = OnvoTheme.colors.text,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Checked(
    game: CheckedGame,
    picking: FilePicking,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().cardSurface(isRaised = true).padding(OnvoSpacing.lg), Arrangement.spacedBy(OnvoSpacing.lg)) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(OnvoTheme.colors.accentSoft, OnvoShape.lg), Alignment.Center) {
                Icon(game.source.icon, null, size = 24.dp, tint = OnvoTheme.colors.accent)
            }
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                Arrangement.spacedBy(2.dp),
            ) {
                FileName(game.fileName, TextAlign.Start)
                Hint(tr("studio.upload.checked"), icon = OnvoIcon.CheckCircle, tone = HintTone.Success)
            }
            IconButton(OnvoIcon.Close, tr("studio.upload.remove"), onRemove, size = 36.dp)
        }
        SizeBreakdown(game.size)
        Hairline()
        FlowLayout(spacing = OnvoSpacing.sm, lineSpacing = OnvoSpacing.sm) {
            OnvoButton(tr("studio.upload.another"), picking.onFiles, kind = ButtonKind.Secondary, size = ButtonSize.Small)
            OnvoButton(tr("studio.upload.folder"), picking.onFolder, kind = ButtonKind.Plain, size = ButtonSize.Small)
        }
    }
}

private val GameSourceKind.icon: OnvoIcon
    get() =
        when (this) {
            GameSourceKind.Archive -> OnvoIcon.DocumentZip
            GameSourceKind.Folder, GameSourceKind.Files -> OnvoIcon.Folder
            GameSourceKind.Page -> OnvoIcon.Document
            GameSourceKind.Script -> OnvoIcon.DocumentCode
        }

@Composable
private fun Stage(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().cardSurface(isRaised = true).padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.xxl),
        Arrangement.spacedBy(OnvoSpacing.lg),
        Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun Mark(
    icon: OnvoIcon,
    isProblem: Boolean = false,
) {
    val colors = OnvoTheme.colors
    Box(Modifier.size(76.dp).background(if (isProblem) colors.dangerSoft else colors.accentSoft, OnvoShape.xxl), Alignment.Center) {
        Icon(icon, null, size = 34.dp, tint = if (isProblem) colors.danger else colors.accent)
    }
}

@Composable
private fun Pickers(
    picking: FilePicking,
    isAgain: Boolean,
) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        OnvoButton(
            tr(if (isAgain) "studio.upload.another" else "studio.android.upload.files"),
            picking.onFiles,
            icon = OnvoIcon.DocumentZip,
            size = ButtonSize.Large,
            fullWidth = true,
        )
        OnvoButton(
            tr("studio.upload.folder"),
            picking.onFolder,
            icon = OnvoIcon.Folder,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }
}

@Composable
private fun FileName(
    name: String,
    align: TextAlign = TextAlign.Center,
) = Text(
    name,
    style = OnvoTheme.type.label,
    color = OnvoTheme.colors.text,
    textAlign = align,
    maxLines = 1,
    overflow = TextOverflow.MiddleEllipsis,
)
