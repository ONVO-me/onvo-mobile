package me.onvo.feature.questions.question

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoCountry
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OnvoRow
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.formatDateTime
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.SenderHint
import me.onvo.domain.questions.SenderLocation

/** The few things ONVO Plus tells about an anonymous sender. Never a name, and it says so. */
@Composable
internal fun SenderHintsSheet(
    question: Question,
    place: SenderLocation?,
    onDismiss: () -> Unit,
    onPlans: () -> Unit,
) {
    OnvoSheet(onDismiss) {
        SheetHeader(tr("inbox.senderInfo.title"))
        SenderHints(question, place, onPlans, Modifier.verticalScroll(rememberScrollState()))
    }
}

@Composable
internal fun SenderHints(
    question: Question,
    place: SenderLocation?,
    onPlans: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hint = question.hint as? SenderHint.Revealed
    val code = (hint?.country ?: place?.country)?.uppercase()
    val country = code?.let(OnvoCountry.byCode::get)
    Column(
        modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.xl),
        Arrangement.spacedBy(OnvoSpacing.xl),
        Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(104.dp).background(OnvoTheme.colors.fill, CircleShape), Alignment.Center) {
            when {
                hint == null -> Icon(OnvoIcon.Lock, null, size = 40.dp, tint = OnvoTheme.colors.text)
                country != null -> Text(country.flag, Modifier.clearAndSetSemantics {}, style = OnvoTheme.type.display)
                else -> Icon(OnvoIcon.Globe, null, size = 44.dp, tint = OnvoTheme.colors.textSecondary)
            }
        }
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            Arrangement.spacedBy(OnvoSpacing.xs),
            Alignment.CenterHorizontally,
        ) {
            val title =
                when {
                    hint == null -> tr("questions.hints.locked.title")
                    else -> country?.name(LocalLanguage.current) ?: code ?: tr("inbox.hint.unknownLocation")
                }
            Text(title, style = OnvoTheme.type.title, color = OnvoTheme.colors.text, textAlign = TextAlign.Center)
            if (hint != null && code != null) {
                Text(tr("inbox.senderInfo.approx"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            }
        }
        if (hint == null) {
            Text(
                tr("inbox.senderInfo.lockedSubtitle"),
                style = OnvoTheme.type.callout,
                color = OnvoTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            OnvoButton(tr("inbox.hint.bannerCta"), onPlans, size = ButtonSize.Large, fullWidth = true)
        } else {
            GroupedSection(footer = tr("inbox.senderInfo.subtitle"), isRaised = true) {
                OnvoRow(
                    tr("inbox.senderInfo.device"),
                    icon = OnvoIcon.PhoneDevice,
                    value = hint.device ?: tr("inbox.hint.unknownDevice"),
                )
                hint.id?.let {
                    OnvoRow(tr("inbox.senderInfo.senderId"), icon = OnvoIcon.Fingerprint, value = OnvoFormat.leftToRight(it))
                }
                OnvoRow(tr("inbox.senderInfo.asked"), icon = OnvoIcon.Clock, value = formatDateTime(question.createdAt))
            }
        }
    }
}
