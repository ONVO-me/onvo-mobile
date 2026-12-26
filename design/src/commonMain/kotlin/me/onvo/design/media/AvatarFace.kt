package me.onvo.design.media

/** What an avatar shows: a photo, a letter, or a mask for people who ask anonymously. */
internal sealed interface AvatarFace {
    data class Picture(
        val url: String,
        val fallback: String?,
    ) : AvatarFace

    data class Initial(
        val letter: String,
    ) : AvatarFace

    /** Nothing is known about the person, not even a name. */
    data object Person : AvatarFace

    data object Guest : AvatarFace

    companion object {
        fun of(
            url: String?,
            fallback: String? = null,
            name: String,
            isGuest: Boolean = false,
        ): AvatarFace {
            val addresses = listOfNotNull(url, fallback)
            if (isGuest || addresses.any { "/guest-avatar." in it }) return Guest
            val photos = addresses.filterNot(::isStandIn).mapNotNull { MediaUrl.resolve(it) }.distinct()
            return if (photos.isEmpty()) without(name) else Picture(photos[0], photos.getOrNull(1))
        }

        fun without(name: String): AvatarFace = CoverTone.initial(name)?.let(::Initial) ?: Person

        private val standIn = Regex("""/avatar/0{32}(\?|$)|/profile/user\.jpg$""", RegexOption.IGNORE_CASE)

        /**
         * The API sends the address of a gray figure for accounts without a photo. A letter tells
         * people apart, so that figure is not shown. The web client does the same.
         */
        private fun isStandIn(address: String): Boolean = address.isBlank() || standIn.containsMatchIn(address)
    }
}
