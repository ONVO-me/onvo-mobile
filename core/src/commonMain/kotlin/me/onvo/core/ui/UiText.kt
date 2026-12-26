package me.onvo.core.ui

import me.onvo.core.text.Strings

/**
 * Localization-ready string descriptor that can flow from `:presentation` / `:domain`
 * to `:ui` without requiring direct resource access from the lower layers.
 *
 * The `:ui` layer resolves [UiText] to a real [String] via Compose Resources at
 * render time. Per SPEC.md §11/§19, no hardcoded user-facing strings outside `:ui`.
 *
 * For dynamic strings (e.g. server-supplied error messages, usernames) that aren't
 * localizable, use [DynamicString]. For pluralization or argument substitution,
 * use [Resource] with [args].
 */
sealed interface UiText {
    /**
     * A static reference to a Compose Resources string. The `resourceKey` is the
     * generated string identifier (e.g. `Res.string.login_button_label`).
     * Stored as a String here to keep `:core` free of Compose Resources types.
     */
    data class Resource(
        val resourceKey: String,
        val args: List<Any> = emptyList(),
    ) : UiText

    /** Raw runtime-only string — used for server-supplied content (usernames, etc). */
    data class DynamicString(
        val value: String,
    ) : UiText
}

/** The text in the language of the app. Values of [UiText.Resource] are pairs of a name and what stands for it. */
fun UiText.text(): String = when (this) {
    is UiText.DynamicString -> value
    is UiText.Resource ->
        Strings.text(
            resourceKey,
            Strings.language.value,
            args.filterIsInstance<Pair<*, *>>().associate { (name, value) ->
                name.toString() to
                    value
            },
        )
}
