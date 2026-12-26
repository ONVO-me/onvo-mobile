package me.onvo.data.account

import kotlinx.serialization.json.JsonElement
import me.onvo.data.api.jsonBody
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.account.PreferenceField
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.SafetyPreference

/** A change that shows before the server has it. */
internal sealed interface SettingsChange {
    val field: PreferenceField

    fun over(saved: AccountPreferences): AccountPreferences

    fun isIn(saved: AccountPreferences): Boolean

    data class Switch(
        override val field: PreferenceKey,
        val value: Boolean,
    ) : SettingsChange {
        override fun over(saved: AccountPreferences) = saved.with(field, value)

        override fun isIn(saved: AccountPreferences) = saved[field] == value
    }

    data class Countries(
        override val field: CountryRule.Channel,
        val rule: CountryRule,
    ) : SettingsChange {
        override fun over(saved: AccountPreferences) = saved.withCountries(field, rule)

        override fun isIn(saved: AccountPreferences) = saved.countries(field).cleaned == rule
    }
}

internal fun Collection<SettingsChange>.over(saved: AccountPreferences): AccountPreferences =
    fold(saved) { shown, change -> change.over(shown) }

/**
 * The body that saves [changes] on top of [saved]. Older servers replace the notifications as a
 * whole, so those always go together.
 */
internal fun preferenceBody(
    changes: Collection<SettingsChange>,
    saved: AccountPreferences,
): JsonElement {
    val change = changes.first()
    return when (val field = change.field) {
        is NotificationPreference -> preference("notifications", changes.over(saved).notifications.saved)
        is SafetyPreference -> preference("safety", mapOf(field.wire to (change as SettingsChange.Switch).value))
        is InboxPreference -> preference("inbox", mapOf(field.wire to (change as SettingsChange.Switch).value))
        is CountryRule.Channel -> preference("inbox", mapOf(field.wire to (change as SettingsChange.Countries).rule.body()))
        else -> throw IllegalArgumentException("Not saved with the preferences: $field")
    }
}

internal fun preference(
    section: String,
    value: Any,
): JsonElement = jsonBody("section" to section, "value" to value)

private fun CountryRule.body() = mapOf("mode" to mode.wire, "countries" to countries)
