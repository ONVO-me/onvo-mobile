package me.onvo.feature.share.link

import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.SafetyPreference
import me.onvo.navigation.AppLink

/** Who can use the own message link with the current settings. */
internal sealed interface MessageLinkRule {
    data object Unknown : MessageLinkRule

    data object Open : MessageLinkRule

    /** [section] of the settings keeps some people out. */
    data class Limited(
        val section: AppLink.SettingsSection,
    ) : MessageLinkRule

    companion object {
        fun of(preferences: AccountPreferences?): MessageLinkRule = when {
            preferences == null -> Unknown
            preferences.inbox[InboxPreference.Paused] || preferences.inbox[InboxPreference.FollowingOnly] ->
                Limited(AppLink.SettingsSection.Inbox)
            preferences.safety[SafetyPreference.RegisteredOnly] ||
                preferences.safety[SafetyPreference.VerifiedOnly] ||
                preferences.questionCountries.mode != CountryRule.Mode.All -> Limited(AppLink.SettingsSection.Safety)
            else -> Open
        }
    }
}
