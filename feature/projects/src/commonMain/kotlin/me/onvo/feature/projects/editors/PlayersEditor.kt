package me.onvo.feature.projects.editors

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.Choice
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.StepperRow
import me.onvo.design.components.ToggleRow
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.ListingForm
import me.onvo.domain.build.RoomCollection
import me.onvo.domain.games.GameLimits
import me.onvo.feature.projects.project.Disclosure
import me.onvo.feature.projects.project.EditorState
import me.onvo.feature.projects.project.ProjectIntent

/** Who plays together, and what rooms remember. */
@Composable
internal fun PlayersEditor(
    form: ListingForm,
    editor: EditorState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val motion = OnvoTheme.motion

    fun change(change: (ListingForm) -> ListingForm) = onIntent(ProjectIntent.Change(change))
    EditorPart(tr("studio.players.mode")) {
        SegmentedPills(
            form.isOnline,
            persistentListOf(
                Choice(false, tr("studio.players.mode.solo"), OnvoIcon.Person),
                Choice(true, tr("studio.players.mode.multi"), OnvoIcon.People),
            ),
            { isOn -> change { it.withOnline(isOn) } },
            fullWidth = true,
            label = tr("studio.players.mode"),
        )
        AnimatedVisibility(form.isOnline, enter = motion.unfold, exit = motion.fold) {
            GroupedSection(isRaised = true) {
                StepperRow(
                    tr("studio.players.capacity"),
                    form.capacity,
                    { seats -> change { it.withCapacity(seats) } },
                    GameLimits.onlineCapacity,
                )
                StepperRow(
                    tr("studio.players.minimum"),
                    form.minPlayers,
                    { seats -> change { it.copy(minPlayers = seats.coerceIn(1, it.capacity)) } },
                    1..form.capacity,
                )
            }
        }
    }
    GroupedSection(isRaised = true) {
        ToggleRow(
            tr("studio.players.guests"),
            form.allowsGuests,
            { isOn -> change { it.copy(allowsGuests = isOn) } },
            detail = tr(if (form.allowsGuests) "studio.players.guests.on" else "studio.players.guests.off"),
        )
    }
    AnimatedVisibility(form.isOnline, enter = motion.unfold, exit = motion.fold) { Advanced(form, editor, onIntent, ::change) }
}

@Composable
private fun Advanced(
    form: ListingForm,
    editor: EditorState,
    onIntent: (ProjectIntent) -> Unit,
    change: ((ListingForm) -> ListingForm) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Disclosure(tr("studio.players.advanced"), editor.showsAdvanced, isHeadline = true) {
            onIntent(ProjectIntent.ShowAdvanced(!editor.showsAdvanced))
        }
        AnimatedVisibility(editor.showsAdvanced, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Column(Modifier.padding(top = OnvoSpacing.md), Arrangement.spacedBy(OnvoSpacing.xl)) {
                GroupedSection(isRaised = true) {
                    ToggleRow(
                        tr("studio.players.hostSave"),
                        form.startsFromHostSave,
                        { isOn -> change { it.copy(startsFromHostSave = isOn) } },
                        detail = tr("studio.players.hostSave.note"),
                    )
                }
                EditorPart(tr("studio.players.data"), note = tr("studio.players.data.note")) {
                    for (collection in form.collections) {
                        key(collection.id) {
                            CollectionCard(
                                collection,
                                problem(collection, form, editor.showsProblems),
                                { next ->
                                    change { form ->
                                        form.copy(
                                            collections =
                                                form.collections
                                                    .map {
                                                        if (it.id ==
                                                            next.id
                                                        ) {
                                                            next
                                                        } else {
                                                            it
                                                        }
                                                    }.toImmutableList(),
                                        )
                                    }
                                },
                            ) {
                                change { form ->
                                    form.copy(collections = form.collections.filterNot { it.id == collection.id }.toImmutableList())
                                }
                            }
                        }
                    }
                    if (form.collections.size < RoomCollection.LIMIT) {
                        OnvoButton(
                            tr("studio.players.data.add"),
                            {
                                change { form ->
                                    val added = RoomCollection("", RoomCollection.Writer.Owner.wire)
                                    form.copy(collections = (form.collections + added).toImmutableList())
                                }
                            },
                            icon = OnvoIcon.Plus,
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun problem(
    collection: RoomCollection,
    form: ListingForm,
    showsProblems: Boolean,
): String? = when {
    ListingForm.Problem.SameCollection(collection.id) in form.problems -> tr("studio.players.data.duplicate")
    ListingForm.Problem.CollectionName(collection.id) !in form.problems -> null
    // Nobody has typed anything yet.
    !showsProblems && collection.name.isEmpty() -> null
    else -> tr("studio.players.data.name.hint")
}

/** One kind of room data: its name and who may change it. */
@Composable
private fun CollectionCard(
    collection: RoomCollection,
    problem: String?,
    onChange: (RoomCollection) -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().cardSurface(OnvoShape.xxl, isRaised = true).padding(OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        OnvoTextField(
            tr("studio.players.data.name"),
            collection.name,
            // Too long is marked below the field.
            { onChange(collection.copy(name = it)) },
            error = problem,
            isLatin = true,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            WriterMenu(collection, onChange, Modifier.weight(1f))
            IconButton(OnvoIcon.Trash, tr("studio.players.data.remove"), onRemove)
        }
    }
}

@Composable
private fun WriterMenu(
    collection: RoomCollection,
    onChange: (RoomCollection) -> Unit,
    modifier: Modifier,
) {
    var isOpen by remember { mutableStateOf(false) }
    val colors = OnvoTheme.colors
    val label = tr("studio.players.data.access")
    val words = writer(collection.write)
    Box(modifier) {
        Row(
            Modifier
                .pressable({ isOpen = true }, shape = OnvoShape.md)
                .semantics(mergeDescendants = true) {
                    contentDescription = label
                    stateDescription = words
                }.heightIn(min = OnvoSize.touch),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            Text(words, Modifier.weight(1f, fill = false), style = OnvoTheme.type.label, color = colors.text)
            Icon(OnvoIcon.ChevronDown, null, size = 16.dp, tint = colors.textSecondary)
        }
        OnvoMenu(
            isOpen,
            { isOpen = false },
            RoomCollection.Writer.entries.map { rule ->
                MenuEntry(writer(rule.wire), isChecked = rule.wire == collection.write) { onChange(collection.copy(write = rule.wire)) }
            },
            label,
        )
    }
}

/** A rule of a newer version of the app stands there as it is. */
@Composable
private fun writer(rule: String): String = if (RoomCollection.Writer.of(rule) == null) rule else tr("studio.players.data.$rule")
