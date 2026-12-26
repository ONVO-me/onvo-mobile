package me.onvo.feature.share.card

/** The looks of a share card, in the order of the picker. It opens on a free one. */
internal enum class ShareCardTemplate(
    val titleKey: String,
    /** Belongs to Plus. Everybody can try it on. */
    val isPremium: Boolean = false,
) {
    Noir("share.template.noir"),
    Mono("share.template.mono"),
    Container("share.template.container"),
    Aurora("share.template.aurora", isPremium = true),
    Sunset("share.template.sunset", isPremium = true),
    Minimal("share.template.minimal", isPremium = true),
    Frost("share.template.frost", isPremium = true),
    Retro("share.template.retro", isPremium = true),
    Bubble("share.template.bubble", isPremium = true),
    Midnight("share.template.midnight"),
    Spotlight("share.template.spotlight"),
    Ocean("share.template.ocean"),
}
