package me.onvo.presentation.feature.settings

import me.onvo.domain.feature.profile.SocialLinkKind

/**
 * Exact 16 social link types from iOS `Core/Models/Profile.swift` (`enum LinkType`), in iOS picker
 * order. Maps cleanly between backend wire codes (`ig`, `tw`, …, `gm`) and [SocialLinkKind].
 */
enum class ProfileLinkType(
    val wire: String,
    val label: String,
    val prefix: String,
    val kind: SocialLinkKind,
) {
    Instagram("ig", "Instagram", "https://instagram.com/", SocialLinkKind.Instagram),
    X("tw", "X", "https://x.com/", SocialLinkKind.Twitter),
    TikTok("tk", "TikTok", "https://tiktok.com/@", SocialLinkKind.TikTok),
    YouTube("yt", "YouTube", "https://youtube.com/@", SocialLinkKind.YouTube),
    Spotify("sp", "Spotify", "https://open.spotify.com/user/", SocialLinkKind.Spotify),
    GitHub("gh", "GitHub", "https://github.com/", SocialLinkKind.GitHub),
    LinkedIn("ln", "LinkedIn", "https://linkedin.com/in/", SocialLinkKind.LinkedIn),
    Facebook("fb", "Facebook", "https://facebook.com/", SocialLinkKind.Facebook),
    SoundCloud("sc", "SoundCloud", "https://soundcloud.com/", SocialLinkKind.SoundCloud),
    Pinterest("pt", "Pinterest", "https://pinterest.com/", SocialLinkKind.Pinterest),
    Snapchat("sn", "Snapchat", "https://snapchat.com/add/", SocialLinkKind.Snapchat),
    Reddit("rd", "Reddit", "https://reddit.com/user/", SocialLinkKind.Reddit),
    WhatsApp("wa", "WhatsApp", "https://wa.me/", SocialLinkKind.WhatsApp),
    Behance("bh", "Behance", "https://behance.net/", SocialLinkKind.Behance),
    Anghami("an", "Anghami", "https://anghami.com/", SocialLinkKind.Anghami),
    Email("gm", "Email", "mailto:", SocialLinkKind.Email),
    ;

    companion object {
        fun fromWire(wire: String?): ProfileLinkType {
            val normalized = wire?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wire == normalized }
                ?: when (normalized) {
                    "instagram" -> Instagram
                    "twitter", "x" -> X
                    "tiktok" -> TikTok
                    "youtube" -> YouTube
                    "spotify" -> Spotify
                    "github" -> GitHub
                    "linkedin" -> LinkedIn
                    "facebook" -> Facebook
                    "soundcloud" -> SoundCloud
                    "pinterest" -> Pinterest
                    "snapchat" -> Snapchat
                    "reddit" -> Reddit
                    "whatsapp" -> WhatsApp
                    "behance" -> Behance
                    "anghami" -> Anghami
                    "email", "mail", "gmail" -> Email
                    else -> Instagram
                }
        }

        fun fromKind(kind: SocialLinkKind): ProfileLinkType =
            entries.firstOrNull { it.kind == kind } ?: Instagram
    }
}

/**
 * Identity-stable editable social link row used by EditProfile.
 */
data class EditableProfileLink(
    val rowId: Long,
    val type: ProfileLinkType = ProfileLinkType.Instagram,
    val url: String = "",
    val title: String? = null,
)

/**
 * Dirty-check and save helpers for profile links.
 *
 * Fixes iOS bug #12: `EditProfileView.linkKeys` hashed only `type + url` and ignored `title`.
 * Including `title.orEmpty()` ensures editing or clearing a link title marks the form dirty.
 */
object ProfileLinkUtils {
    private const val SEP = '\u0001'

    fun fingerprints(links: List<EditableProfileLink>): List<String> =
        links.map { "${it.type.wire}$SEP${it.url}$SEP${it.title.orEmpty()}" }

    fun hasChanged(
        current: List<EditableProfileLink>,
        baseline: List<EditableProfileLink>,
    ): Boolean = fingerprints(current) != fingerprints(baseline)

    /** Drops rows with blank URLs before `POST settings/links` (matches iOS `EditProfileView.save`). */
    fun sanitizeForSave(links: List<EditableProfileLink>): List<EditableProfileLink> =
        links.mapNotNull { row ->
            val trimmedUrl = row.url.trim()
            if (trimmedUrl.isEmpty()) {
                null
            } else {
                val trimmedTitle = row.title?.trim()?.takeIf { it.isNotEmpty() }
                row.copy(url = trimmedUrl, title = trimmedTitle)
            }
        }
}
