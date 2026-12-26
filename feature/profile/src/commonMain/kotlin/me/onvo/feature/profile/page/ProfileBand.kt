package me.onvo.feature.profile.page

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import me.onvo.domain.games.Game
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileHeader

/** The art at the top of a profile. */
@Immutable
sealed interface ProfileBand {
    data object None : ProfileBand

    /** The dimmed face: art is on its way, or there is none to show. */
    data object Face : ProfileBand

    data class OfGame(
        val id: String,
        val image: String,
    ) : ProfileBand

    data class Picture(
        val url: String,
    ) : ProfileBand

    val address: String?
        get() =
            when (this) {
                None, Face -> null
                is OfGame -> image
                is Picture -> url
            }

    companion object {
        fun of(
            profile: Profile,
            access: Profile.Access,
            games: List<Game>,
        ): ProfileBand = when {
            access != Profile.Access.Open || !profile.isAvailable -> None
            profile.header == ProfileHeader.None -> None
            profile.header == ProfileHeader.Image -> profile.headerUrl?.let(::Picture) ?: Face
            else -> games.firstOrNull { it.images.isNotEmpty() }?.let { OfGame(it.id, it.bandImage) } ?: Face
        }

        /** 34% of the width, neither a stripe nor half of a tablet. */
        fun height(width: Dp): Dp = (width * 0.34f).coerceIn(136.dp, 208.dp)
    }
}

/** The first image is on every card already, so wide art shows the second one. */
internal val Game.bandImage: String get() = images.getOrNull(1) ?: images.first()
