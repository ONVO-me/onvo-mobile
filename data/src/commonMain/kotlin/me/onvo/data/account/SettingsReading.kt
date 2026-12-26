package me.onvo.data.account

import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import me.onvo.data.api.JsonRow
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountLink
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.ClockTime
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.Device
import me.onvo.domain.account.LinkCardStyle
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.PreferenceSwitches
import me.onvo.domain.account.SignInProvider

/** `GET settings`. */
internal data class SettingsSnapshot(
    val account: AccountDetails,
    val preferences: AccountPreferences,
)

internal fun JsonRow.settings(): SettingsSnapshot {
    val user = row("user") ?: missing("user")
    // Saving on top of sections that could not be read would erase them, so this must not pass.
    if ("preferences" in this && row("preferences") == null) missing("preferences")
    return SettingsSnapshot(
        account =
            user.accountDetails().copy(
                plusActive = flag("plus_active", or = false),
                links = list("links") { it.link() }.toImmutableList(),
            ),
        preferences = row("preferences")?.preferences() ?: AccountPreferences(),
    )
}

private fun JsonRow.accountDetails() = AccountDetails(
    id = id("id") ?: missing("id"),
    username = text("username"),
    email = text("email"),
    emailVerified = flag("email_verified", or = false),
    providers = SignInProvider.entries.filterTo(LinkedHashSet()) { row("oauth")?.flag(it.wire) == true },
    phone = text("phone"),
    displayName = text("display_name"),
    givenName = text("given_name"),
    // Old accounts have the word instead of nothing.
    gender = text("gender")?.takeIf { it != "unspecified" },
    avatarUrl = text("avatar_url"),
    bio = text("bio"),
    country = text("country"),
    interests = texts("preferred_categories").toImmutableList(),
    isVerified = flag("is_verified", or = false),
    skin = text("profile_skin") ?: "classic",
    header = text("profile_header") ?: "game",
    headerUrl = text("header_url"),
    smallAvatar = flag("small_avatar", or = false),
    showCountry = flag("show_country", or = false),
    showRoom = flag("show_room", or = false),
    createdAt = date("created_at"),
)

private fun JsonRow.link() =
    AccountLink(type = text("type") ?: missing("type"), url = text("url") ?: missing("url"), title = text("title"), id = id("id"))

private fun JsonRow.preferences() = AccountPreferences(
    safety = switches("safety"),
    inbox = switches("inbox"),
    notifications = switches("notifications"),
    isPrivate = text("privacy_status") == "private",
    language = text("language"),
    directCountries = countries(CountryRule.Channel.Direct),
    questionCountries = countries(CountryRule.Channel.Questions),
    card = row("og")?.linkCard(),
    creatorBadge = text("creator_badge"),
)

internal fun JsonRow.linkCard(): LinkCardStyle? = LinkCardStyle(text("accent"), text("tagline")).takeIf { it != LinkCardStyle() }

private fun <K : PreferenceKey> JsonRow.switches(section: String): PreferenceSwitches<K> = PreferenceSwitches(
    row(section)
        ?.json
        .orEmpty()
        .mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.booleanOrNull?.let { key to it }
        }.toMap(),
)

private fun JsonRow.countries(channel: CountryRule.Channel): CountryRule {
    val rule = row("inbox")?.get(channel.wire) ?: return CountryRule.Everyone
    val fields = rule as? JsonObject
    // The server lets nobody through a rule it can not read, so that shows as "nobody" here too.
    val mode = CountryRule.Mode.of((fields?.get("mode") as? JsonPrimitive)?.contentOrNull) ?: return CountryRule(CountryRule.Mode.None)
    val codes = (fields?.get("countries") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    return CountryRule(mode, codes)
}

internal fun JsonRow.schedule(): DailySchedule? {
    val kind = DailySchedule.Kind.of(text("type")) ?: return null
    val start = ClockTime.parse(text("starts_at")) ?: return null
    val end = ClockTime.parse(text("ends_at")) ?: return null
    return DailySchedule(id("id") ?: missing("id"), kind, start, end)
}

internal fun JsonRow.blockedAccount(): BlockedAccount {
    val user = id("target_user_id")
    return BlockedAccount(
        id = id("id") ?: missing("id"),
        userId = user,
        isGuest = flag("is_guest") ?: (user == null),
        label = text("target_label") ?: "ONVO Guest",
        handle = text("target_handle"),
        avatarUrl = text("target_avatar_url"),
    )
}

internal fun JsonRow.device() = Device(
    id = id("id") ?: missing("id"),
    isCurrent = flag("is_current", or = false),
    platform = text("platform"),
    osVersion = text("os_version"),
    model = text("device_model"),
    manufacturer = text("device_manufacturer"),
    appVersion = text("app_version"),
    ipAddress = text("ip_address"),
    lastSeenAt = date("last_seen_at"),
    createdAt = date("created_at"),
)
