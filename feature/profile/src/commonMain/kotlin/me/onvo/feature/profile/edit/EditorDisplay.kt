package me.onvo.feature.profile.edit

import androidx.compose.runtime.Composable
import me.onvo.core.format.OnvoCountry
import me.onvo.design.components.ActionRow
import me.onvo.design.components.CountryFlag
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.ToggleRow
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.feature.profile.edit.EditProfileContract.Intent

/** What visitors see, and who may see it. */
@Composable
internal fun EditorDisplay(
    draft: ProfileDraft,
    onIntent: (Intent) -> Unit,
    onCountry: () -> Unit,
) {
    val country = draft.country?.let { OnvoCountry.byCode[it] }
    val language = LocalLanguage.current
    GroupedSection(title = tr("editProfile.display.title"), isRaised = true) {
        ActionRow(
            title = tr("settings.account.country"),
            onClick = onCountry,
            value = country?.name(language) ?: tr("editProfile.country.none"),
            accessory = RowAccessory.Chevron,
            leading = country?.let { { CountryFlag(it.id) } },
        )
        ToggleRow(
            title = tr("editProfile.display.country"),
            isOn = draft.showCountry && country != null,
            onChange = { onIntent(Intent.ShowCountry(it)) },
            detail = country?.let { tr("editProfile.display.countryText", "country" to it.label(language)) },
            enabled = country != null,
        )
        ToggleRow(
            title = tr("editProfile.display.room"),
            isOn = draft.showRoom,
            onChange = { onIntent(Intent.ShowRoom(it)) },
            detail = tr("editProfile.display.roomText"),
        )
        ToggleRow(tr("editProfile.display.smallPhoto"), draft.smallAvatar, { onIntent(Intent.SmallPhoto(it)) })
        draft.isPrivate?.let { isPrivate ->
            ToggleRow(tr("privacy.account"), isPrivate, { onIntent(Intent.Private(it)) }, detail = tr("privacy.hint"))
        }
    }
}
