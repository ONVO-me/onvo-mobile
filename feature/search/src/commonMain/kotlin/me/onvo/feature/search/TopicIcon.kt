package me.onvo.feature.search

import me.onvo.design.icons.OnvoIcon
import me.onvo.domain.posts.Category

/** The picture of a topic. */
internal val Category.icon: OnvoIcon
    get() =
        when (slug) {
            "gaming" -> OnvoIcon.Games
            "technology" -> OnvoIcon.Computer
            "business_finance" -> OnvoIcon.TrendUp
            "health" -> OnvoIcon.Heart
            "entertainment" -> OnvoIcon.Film
            "sports" -> OnvoIcon.Trophy
            "food" -> OnvoIcon.Flame
            "education" -> OnvoIcon.Book
            "science" -> OnvoIcon.Rocket
            "arts_design" -> OnvoIcon.Palette
            "travel" -> OnvoIcon.Globe
            "lifestyle" -> OnvoIcon.Sun
            else -> OnvoIcon.Chat
        }
