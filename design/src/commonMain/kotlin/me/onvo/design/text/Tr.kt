package me.onvo.design.text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import me.onvo.core.text.Strings
import me.onvo.design.theme.LocalLanguage

/** The words behind a key, in the language of the app. `{name}` places take the values. */
@Composable
@ReadOnlyComposable
fun tr(
    key: String,
    vararg values: Pair<String, Any?>,
): String = Strings.text(key, LocalLanguage.current, values.toMap())

/** The form that fits a number. `{count}` in the text is the number. */
@Composable
@ReadOnlyComposable
fun trPlural(
    key: String,
    count: Int,
    vararg values: Pair<String, Any?>,
): String = Strings.plural(key, count, LocalLanguage.current, values.toMap())
