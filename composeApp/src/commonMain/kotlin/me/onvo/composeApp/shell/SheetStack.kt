package me.onvo.composeApp.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle as DesignStyle
import me.onvo.navigation.SheetStyle

/** All open sheets, each over the one that opened it. Every sheet has view models of its own, which end with it. */
@Composable
internal fun SheetStack(
    sheets: List<OpenSheet>,
    screens: Screens,
    onClosed: (Int) -> Unit,
) {
    val entries =
        rememberDecoratedNavEntries(
            backStack = sheets,
            entryDecorators =
                listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
            entryProvider = { open ->
                NavEntry(open, "sheet/${open.id}") { screens.of(it.sheet)?.content?.invoke(it.sheet) ?: MissingPage() }
            },
        )
    for ((index, open) in sheets.withIndex()) {
        // The entries follow one step behind when a sheet closes.
        val entry = entries.getOrNull(index) ?: continue
        key(open.id) {
            OnvoSheet(
                onDismiss = { onClosed(open.id) },
                style = (screens.of(open.sheet)?.style ?: SheetStyle.Fitted).inDesign,
            ) { entry.Content() }
        }
    }
}

private val SheetStyle.inDesign: DesignStyle
    get() =
        when (this) {
            SheetStyle.Fitted -> DesignStyle.Fitted
            SheetStyle.Half -> DesignStyle.Half
            SheetStyle.Tall -> DesignStyle.Tall
            SheetStyle.Cover -> DesignStyle.Cover
            SheetStyle.Stage -> DesignStyle.Stage
        }
