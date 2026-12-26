package me.onvo.shared.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.pressable
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route

/** From this text size on there is no room for a name next to a button. */
internal const val LARGE_TEXT = 1.5f

/**
 * A person in any list: face, name with seals, handle, and one control at the end that keeps its
 * own taps. Holding the row opens [personMenu].
 *
 * ```kotlin
 * PersonRow(author, trailing = { FollowButton(author) })
 * ```
 *
 * @param detail one more line, such as the bio or when they were here.
 * @param isButton false for a row inside something that takes the taps itself.
 * @param onClick replaces opening the profile, for lists in a sheet that has to close first.
 * @param onLeave closes the sheet around the list before the menu opens another page.
 */
@Composable
fun PersonRow(
    person: Author,
    modifier: Modifier = Modifier,
    detail: String? = null,
    avatarSize: Dp = 46.dp,
    ring: AuthorRing = AuthorRing.None,
    hasMenu: Boolean = true,
    isButton: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLeave: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
) {
    val navigator = LocalNavigator.current
    val open = onClick ?: { navigator.open(Route.Profile(person.handle)) }
    val identity =
        (if (hasMenu) Modifier.personMenu(person, onLeave) else Modifier)
            .then(if (isButton && (onClick != null || !person.isGuest)) Modifier.pressable(onClick = open) else Modifier)
    if (LocalDensity.current.fontScale >= LARGE_TEXT && trailing != null) {
        Column(modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm)) {
            Identity(person, detail, avatarSize, ring, identity.fillMaxWidth())
            trailing()
        }
    } else {
        Row(
            modifier.fillMaxWidth().heightIn(min = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Identity(person, detail, avatarSize, ring, identity.weight(1f))
            trailing?.invoke()
        }
    }
}

@Composable
private fun Identity(
    person: Author,
    detail: String?,
    avatarSize: Dp,
    ring: AuthorRing,
    modifier: Modifier,
) {
    Row(
        modifier.heightIn(min = 60.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AuthorAvatar(person, size = avatarSize, ring = ring, opens = false)
        Column(Modifier.weight(1f)) {
            AuthorName(person, style = OnvoTheme.type.label)
            if (!person.isGuest) Line("@${person.username}".leftToRight())
            if (!detail.isNullOrBlank()) Line(detail)
        }
    }
}

@Composable
private fun Line(text: String) {
    Text(
        text,
        color = OnvoTheme.colors.textSecondary,
        style = OnvoTheme.type.meta,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A handle keeps its order inside Arabic text. */
fun String.leftToRight(): String = OnvoFormat.leftToRight(this)
