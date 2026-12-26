package me.onvo.feature.profile.edit

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.core.error.PlanReason
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AuthRules
import me.onvo.domain.games.Game
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.people.ProfileSkin

object EditProfileContract {
    /** The two pictures of a profile. */
    enum class Target { Photo, Cover }

    @Immutable
    data class State(
        val account: AccountDetails? = null,
        /** The profile as the server has it. */
        val original: ProfileDraft? = null,
        val draft: ProfileDraft? = null,
        val loadError: AppError? = null,
        val username: UsernameCheck = UsernameCheck.None,
        val games: Games = Games.Loading,
        val isCreator: Boolean = false,
        val photo: Picture = Picture(),
        val cover: Picture = Picture(),
        val isSaving: Boolean = false,
        val saveFailed: Boolean = false,
    ) {
        val hasChanges: Boolean get() = draft != null && original != null && draft.differs(original)

        val canSave: Boolean
            get() =
                hasChanges &&
                    !isSaving &&
                    !photo.isUploading &&
                    !cover.isUploading &&
                    draft?.hasInvalidLinks == false &&
                    !username.blocksSaving

        val hasPhoto: Boolean
            get() = when (draft?.photo) {
                ProfileDraft.Photo.Kept -> account?.avatarUrl != null
                is ProfileDraft.Photo.Uploaded -> true
                ProfileDraft.Photo.Removed, null -> false
            }

        /** The server refuses a photo cover before there is a photo. */
        val hasCoverPhoto: Boolean get() = draft?.headerUpload != null || account?.headerUrl != null

        fun picture(target: Target): Picture = if (target == Target.Photo) photo else cover
    }

    /** What was cropped here, shown before the server has it. */
    @Immutable
    data class Picture(
        val bytes: PictureBytes? = null,
        /** From 0 to 1 while the picture is on its way. */
        val progress: Float? = null,
        val failed: Boolean = false,
    ) {
        val isUploading: Boolean get() = progress != null
    }

    /** Compares by identity: the bytes of a picture are never changed. */
    @Immutable
    class PictureBytes(
        val data: ByteArray,
    )

    enum class UsernameCheck {
        None,
        Invalid,
        Checking,
        Free,
        Taken,

        /** Nobody could say. Saving may still work. */
        Unknown,
        ;

        val blocksSaving: Boolean get() = this == Invalid || this == Taken || this == Checking

        companion object {
            /** What can be said without the server. Null has to be asked. */
            fun local(
                name: String,
                current: String,
            ): UsernameCheck? = when {
                name == current -> None
                !AuthRules.isUsername(name) -> Invalid
                else -> null
            }
        }
    }

    @Immutable
    sealed interface Games {
        data object Loading : Games

        data object Failed : Games

        data class Loaded(
            val all: ImmutableList<Game> = persistentListOf(),
        ) : Games {
            val pinned: Game? get() = all.firstOrNull(Game::pinned)
        }
    }

    sealed interface Intent {
        data object Load : Intent

        data object LoadGames : Intent

        data class Username(
            val text: String,
        ) : Intent

        data class DisplayName(
            val text: String,
        ) : Intent

        data class GivenName(
            val text: String,
        ) : Intent

        data class Bio(
            val text: String,
        ) : Intent

        data class Interest(
            val topic: String,
        ) : Intent

        data class Skin(
            val skin: ProfileSkin,
        ) : Intent

        data class Header(
            val header: ProfileHeader,
        ) : Intent

        data class Country(
            val code: String,
        ) : Intent

        data class ShowCountry(
            val isOn: Boolean,
        ) : Intent

        data class ShowRoom(
            val isOn: Boolean,
        ) : Intent

        data class SmallPhoto(
            val isOn: Boolean,
        ) : Intent

        data class Private(
            val isOn: Boolean,
        ) : Intent

        data class Badge(
            val artwork: String,
        ) : Intent

        data class AddLink(
            val type: LinkType,
        ) : Intent

        data class ChangeLink(
            val key: String,
            val url: String,
        ) : Intent

        data class MoveLink(
            val key: String,
            val by: Int,
        ) : Intent

        data class RemoveLink(
            val key: String,
        ) : Intent

        /** Takes effect at once, also when the editor is left without saving. */
        data class Pin(
            val gameId: String,
        ) : Intent

        /** A picture that was cropped. It uploads at once, so that saving is quick. */
        class Use(
            val target: Target,
            val picture: ByteArray,
        ) : Intent

        data object RemovePhoto : Intent

        data object Save : Intent
    }

    sealed interface Effect {
        data object Saved : Effect

        data object SaveFailed : Effect

        data object PinFailed : Effect

        /** The account can not take another photo. */
        data class LimitReached(
            val reason: PlanReason,
        ) : Effect
    }
}
