package me.onvo.feature.stories.sheets

import me.onvo.domain.stories.Story
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.shared.people.toSharePerson

/**
 * What the share sheet shows of a story. Only the own story knows who may open its address:
 * nobody else is told how private an account is.
 */
internal fun Story.toShareItem(
    address: PublicAddress,
    art: String?,
    audience: ShareItem.Audience?,
): ShareItem = ShareItem(
    kind = ShareItem.Kind.Story,
    author = user.toSharePerson(),
    url = address.story(id, user.username),
    text = caption,
    picture = imageUrl ?: art,
    audience = audience,
)
