package me.onvo.domain.account

import me.onvo.domain.stories.RingStyle

/**
 * One section of switches as the server has it. It keeps every switch the server sent, also those
 * this app does not know, because the notifications are saved as a whole.
 */
data class PreferenceSwitches<K : PreferenceKey>(
    val saved: Map<String, Boolean> = emptyMap(),
) {
    operator fun get(key: K): Boolean = read(key)

    private fun read(key: PreferenceKey): Boolean = saved[key.wire] ?: key.follows?.let(::read) ?: key.default

    /**
     * Everything as it is on screen, with one change. A switch that follows another one keeps its
     * value when the other one changes.
     */
    fun with(
        key: K,
        value: Boolean,
        all: List<K>,
    ): PreferenceSwitches<K> = PreferenceSwitches(saved + all.associate { it.wire to read(it) } + (key.wire to value))

    fun with(
        key: K,
        value: Boolean,
    ): PreferenceSwitches<K> = PreferenceSwitches(saved + (key.wire to value))
}

/** The preferences of the signed-in account, ready for the settings screens. */
data class AccountPreferences(
    val safety: PreferenceSwitches<SafetyPreference> = PreferenceSwitches(),
    val inbox: PreferenceSwitches<InboxPreference> = PreferenceSwitches(),
    val notifications: PreferenceSwitches<NotificationPreference> = PreferenceSwitches(),
    /** New followers need an approval. */
    val isPrivate: Boolean = false,
    /** "en" or "ar". The server writes mails and push messages in it. */
    val language: String? = null,
    val directCountries: CountryRule = CountryRule.Everyone,
    val questionCountries: CountryRule = CountryRule.Everyone,
    /** The look of the link card, with ONVO Plus. */
    val card: LinkCardStyle? = null,
    /** The artwork a Creator chose for the badge. Null shows the standard one. */
    val creatorBadge: String? = null,
    /** Custom story ring for ONVO Plus (`preferences.story_ring`). */
    val ring: RingStyle = RingStyle.Standard,
    val directAudience: DirectAudience = DirectAudience.Everyone,
) {
    fun countries(channel: CountryRule.Channel): CountryRule = when (channel) {
        CountryRule.Channel.Direct -> directCountries
        CountryRule.Channel.Questions -> questionCountries
    }

    fun withCountries(
        channel: CountryRule.Channel,
        rule: CountryRule,
    ): AccountPreferences = when (channel) {
        CountryRule.Channel.Direct -> copy(directCountries = rule)
        CountryRule.Channel.Questions -> copy(questionCountries = rule)
    }

    operator fun get(key: PreferenceKey): Boolean = when (key) {
        is SafetyPreference -> safety[key]
        is InboxPreference -> inbox[key]
        is NotificationPreference -> notifications[key]
    }

    fun with(
        key: PreferenceKey,
        value: Boolean,
    ): AccountPreferences = when (key) {
        is SafetyPreference -> copy(safety = safety.with(key, value))
        is InboxPreference -> copy(inbox = inbox.with(key, value))
        is NotificationPreference -> copy(notifications = notifications.with(key, value, NotificationPreference.entries))
    }
}

/** How the link card of the account looks elsewhere. */
data class LinkCardStyle(
    /** "#rrggbb". Null is the standard colour. */
    val accent: String? = null,
    val tagline: String? = null,
) {
    companion object {
        const val TAGLINE_LIMIT = 80
    }
}
