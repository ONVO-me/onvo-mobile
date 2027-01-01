package me.onvo.feature.profile.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.SearchField
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.LookCategory
import me.onvo.domain.people.ProfileLook
import me.onvo.domain.people.ProfileSkin

/**
 * Full-gallery look browser (`AllLooks.swift`) driven by server `look_categories` (including "New"),
 * with live search, category chips, adaptive iPad/phone grid, and selection ring.
 */
@Composable
internal fun AllLooksSheet(
    looks: List<ProfileLook>,
    categories: List<LookCategory>,
    current: ProfileSkin,
    selected: ProfileSkin?,
    hasPlus: Boolean,
    newSkins: Set<ProfileSkin>,
    onPick: (ProfileSkin) -> Unit,
    onClose: () -> Unit,
) {
    val language = LocalLanguage.current
    val colors = OnvoTheme.colors
    val isLarge = isLargeText()
    var query by remember { mutableStateOf("") }
    var activeCategoryId by remember { mutableStateOf<String?>(null) }

    val offered =
        remember(categories, looks, language) {
            val source = categories.ifEmpty { LooksSearch.categories(looks) }
            source.mapNotNull { cat -> LooksSearch.categoryTitle(cat, language)?.let { cat to it } }
        }
    val activeCategory = offered.firstOrNull { it.first.id == activeCategoryId }?.first
    val shown =
        remember(query, activeCategory, looks) {
            LooksSearch.find(query, activeCategory, looks)
        }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(title = tr("looks.all"), onClose = onClose)

        SearchField(
            text = query,
            onTextChange = { query = it },
            prompt = tr("looks.search"),
            modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs),
        )

        if (offered.isNotEmpty()) {
            val allLabel = tr("looks.all")
            val chips =
                remember(offered, allLabel) {
                    (listOf(Choice<String?>(null, allLabel)) + offered.map { (cat, title) -> Choice<String?>(cat.id, title) })
                        .toImmutableList()
                }
            ChipBar(
                selection = activeCategoryId,
                choices = chips,
                onSelect = { activeCategoryId = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.xs),
            )
        }

        if (shown.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState(title = tr("games.none.title"), art = EmptyArt.Search)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (isLarge) 150.dp else 104.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                items(shown, key = { it.skin.wire }, contentType = { "all-look" }) { look ->
                    val isSelected = look.skin == selected
                    val isCurrent = look.skin == current
                    val isNew = look.skin in newSkins
                    Column(
                        Modifier
                            .pressable({ onPick(look.skin) }, shape = RoundedCornerShape(20.dp))
                            .padding(2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .then(
                                    if (isSelected) {
                                        Modifier.border(2.5.dp, colors.ring, RoundedCornerShape(20.dp)).padding(4.dp)
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            LookPicture(
                                picture = look.image,
                                radius = 16.dp,
                                isLocked = look.isLocked(hasPlus, current),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (isNew) {
                                Text(
                                    text = tr("looks.isNew"),
                                    style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = OnvoColors.Ink,
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .padding(7.dp)
                                            .background(OnvoColors.Lemon, OnvoShape.pill)
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = look.name(language),
                                style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.text,
                                maxLines = if (isLarge) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (isCurrent) {
                                Icon(OnvoIcon.CheckCircle, null, isSolid = true, size = 15.dp, tint = colors.ring)
                            }
                        }
                    }
                }
            }
        }
    }
}
