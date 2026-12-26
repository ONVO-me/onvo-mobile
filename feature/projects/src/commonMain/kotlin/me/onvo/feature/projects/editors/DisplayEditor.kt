package me.onvo.feature.projects.editors

import androidx.compose.runtime.Composable
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Choice
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.ToggleRow
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.build.ListingForm
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.feature.projects.project.ProjectIntent

/** How the player shows the game: the frame around it, the way the phone is held, the mouse. */
@Composable
internal fun DisplayEditor(
    form: ListingForm,
    onIntent: (ProjectIntent) -> Unit,
) {
    val haptics = rememberHaptics()
    GroupedSection(title = tr("studio.display.layout"), isRaised = true) {
        for (layout in GamePlayerOptions.Layout.entries) {
            ActionRow(
                tr("studio.display.layout.${layout.wire}"),
                {
                    haptics.select()
                    onIntent(ProjectIntent.Change { it.copy(layout = layout) })
                },
                detail = tr("projects.layout.${layout.wire}"),
                accessory = if (form.layout == layout) RowAccessory.Check else RowAccessory.None,
            )
        }
    }
    EditorPart(tr("studio.display.orientation")) {
        SegmentedPills(
            form.orientation,
            GamePlayerOptions.Orientation.entries
                .map { Choice(it, tr("games.info.orientation.${it.wire}")) }
                .toImmutableList(),
            { side -> onIntent(ProjectIntent.Change { it.copy(orientation = side) }) },
            fullWidth = true,
            label = tr("studio.display.orientation"),
        )
    }
    GroupedSection(footer = tr("studio.display.note"), isRaised = true) {
        ToggleRow(
            tr("studio.display.mouse"),
            form.usesMouse,
            { isOn -> onIntent(ProjectIntent.Change { it.copy(usesMouse = isOn) }) },
            detail = tr("studio.display.mouse.note"),
            icon = OnvoIcon.Computer,
        )
    }
}
