package me.onvo.feature.projects.editors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.LocaleList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import me.onvo.design.components.Chip
import me.onvo.design.components.Choice
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.build.ListingForm
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameLimits
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.project.EditorState
import me.onvo.feature.projects.project.ProjectIntent

/** Name and description in both languages, the category and the languages inside the game. */
@Composable
internal fun DetailsEditor(
    form: ListingForm,
    editor: EditorState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val haptics = rememberHaptics()
    Texts(form, editor, onIntent)
    EditorPart(tr("studio.listing.category")) {
        FlowLayout {
            for (category in GameCategory.entries) {
                Chip(
                    tr(category.titleKey),
                    {
                        haptics.select()
                        onIntent(ProjectIntent.Change { it.copy(category = category) })
                    },
                    isOn = form.category == category,
                )
            }
        }
    }
    EditorPart(tr("studio.listing.languages"), note = tr("studio.listing.languages.note")) {
        GroupedSection(isRaised = true) {
            for (language in ListingLanguage.entries) {
                ToggleRow(
                    StudioText.language(language),
                    language in form.languages,
                    { isOn ->
                        onIntent(
                            ProjectIntent.Change {
                                it.copy(languages = (if (isOn) it.languages + language else it.languages - language).toImmutableSet())
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun Texts(
    form: ListingForm,
    editor: EditorState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val haptics = rememberHaptics()
    val language = editor.language
    val isMain = language == form.mainLanguage
    val words = form.words(language)
    var isRemoving by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            SegmentedPills(
                language,
                ListingLanguage.entries
                    .map { option ->
                        val name = StudioText.language(option)
                        val isNew = option != form.mainLanguage && form.words(option).isBlank
                        Choice(option, if (isNew) tr("studio.listing.language.add", "language" to name) else name)
                    }.toImmutableList(),
                { onIntent(ProjectIntent.ShowLanguage(it)) },
                fullWidth = true,
                label = tr("studio.listing.language"),
            )
            Hint(
                tr(
                    when {
                        isMain -> "studio.listing.language.default"
                        words.isBlank -> "studio.listing.language.note"
                        else -> "studio.listing.language.translation"
                    },
                ),
            )
        }
        // Each language keeps its own fields, so the text of one never shows up in the other.
        key(language) {
            val isUnnamed = editor.showsProblems && ListingForm.Problem.NoName(language) in form.problems
            val locales = LocaleList(language.wire)
            OnvoTextField(
                tr("studio.listing.name"),
                words.title,
                { typed ->
                    // A name has one line. Return and pasted breaks become spaces.
                    val line = typed.replace('\n', ' ').clipped(GameLimits.title)
                    onIntent(ProjectIntent.Change { it.with(language, it.words(language).copy(title = line)) })
                },
                prompt = tr("studio.listing.name.placeholder"),
                error =
                    when {
                        !isUnnamed -> null
                        language == ListingLanguage.Arabic -> tr("studio.listing.name.missingArabic")
                        else -> tr("studio.listing.name.missingEnglish")
                    },
                limit = GameLimits.title,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next, hintLocales = locales),
            )
            OnvoTextField(
                tr("studio.listing.description"),
                words.description,
                { typed ->
                    val text = typed.clipped(GameLimits.description)
                    onIntent(ProjectIntent.Change { it.with(language, it.words(language).copy(description = text)) })
                },
                prompt = tr("studio.listing.description.placeholder"),
                limit = GameLimits.description,
                minLines = 5,
                maxLines = 14,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, hintLocales = locales),
            )
        }
        if (!isMain && !words.isBlank) {
            FlowLayout {
                if (words.title.isNotBlank()) {
                    OnvoButton(
                        tr("studio.listing.language.makeDefault"),
                        {
                            haptics.select()
                            onIntent(ProjectIntent.Change { it.withMain(language) })
                        },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                }
                OnvoButton(tr("studio.listing.language.remove"), { isRemoving = true }, kind = ButtonKind.Plain, size = ButtonSize.Small)
            }
        }
    }
    if (isRemoving) {
        ConfirmDialog(
            tr("studio.listing.language.remove"),
            tr("studio.listing.language.remove.body", "language" to StudioText.language(language)),
            tr("studio.listing.language.remove"),
            { onIntent(ProjectIntent.RemoveTranslation) },
            { isRemoving = false },
            isDestructive = true,
            cancelTitle = tr("studio.confirm.cancel"),
        )
    }
}

/** The server counts like this, an emoji as two or more. Half an emoji would be no letter at all. */
internal fun String.clipped(limit: Int): String = when {
    length <= limit -> this
    this[limit - 1].isHighSurrogate() -> take(limit - 1)
    else -> take(limit)
}
