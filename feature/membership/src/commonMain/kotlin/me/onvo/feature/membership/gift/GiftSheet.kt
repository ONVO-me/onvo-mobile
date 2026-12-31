package me.onvo.feature.membership.gift

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.GiftsRepository
import me.onvo.domain.people.Author
import me.onvo.feature.membership.plan.PlanHero
import me.onvo.platform.billing.BillingManager
import me.onvo.platform.billing.BillingPurchaseResult
import me.onvo.platform.billing.GiftBillingProduct
import org.koin.compose.koinInject

private enum class GiftAnswer { Sent, Waiting, Impossible }

/** Gifts ONVO Plus (1, 3, 6, or 12 months) via Apple StoreKit 2 or Google Play Billing. */
@OptIn(ExperimentalUuidApi::class)
@Composable
fun GiftSheetRoot(
    userId: String,
    username: String,
    displayName: String?,
    avatarUrl: String?,
    isForRoom: Boolean = false,
    onDismiss: () -> Unit,
    gifts: GiftsRepository = koinInject(),
    billing: BillingManager = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val person = remember(userId, username, displayName, avatarUrl) {
        Author(id = userId, username = username, displayName = displayName, avatarUrl = avatarUrl)
    }
    val storeCode = billing.storeCode
    val storeProducts by billing.giftProducts.collectAsStateWithLifecycle()

    var selectedMonths by remember { mutableIntStateOf(1) }
    var answer by remember { mutableStateOf<GiftAnswer?>(null) }
    var isGiving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    val fallbackPrices =
        remember {
            listOf(
                GiftBillingProduct(1, "gift_1", "$6", 6_000_000),
                GiftBillingProduct(3, "gift_3", "$16", 16_000_000),
                GiftBillingProduct(6, "gift_6", "$30", 30_000_000),
                GiftBillingProduct(12, "gift_12", "$55", 55_000_000),
            )
        }
    val prices = if (storeProducts.isNotEmpty()) storeProducts else if (billing.isAvailable) emptyList() else fallbackPrices
    val chosen = prices.firstOrNull { it.months == selectedMonths } ?: prices.firstOrNull()

    LaunchedEffect(userId) {
        if (billing.isAvailable && storeProducts.isEmpty()) {
            billing.loadGiftProducts()
        }
        val offer = gifts.offer(userId, storeCode)
        if (offer is AppResult.Success && !offer.value.available && !isGiving && answer == null) {
            answer = GiftAnswer.Impossible
        }
    }

    val title =
        when (answer) {
            GiftAnswer.Sent -> tr("gift.sent")
            GiftAnswer.Waiting -> tr("gift.waiting")
            else -> tr("gift.title")
        }
    val text =
        when (answer) {
            GiftAnswer.Sent -> tr("gift.sent.body", "name" to person.name)
            GiftAnswer.Waiting -> tr("gift.waiting.body", "name" to person.name)
            GiftAnswer.Impossible -> tr("gift.impossible", "name" to person.name)
            null -> tr("gift.lead", "name" to person.name)
        }

    fun give() {
        val picked = chosen ?: return
        if (isGiving) return
        if (!billing.isAvailable) {
            problem = Strings.text("membership.android.elsewhere")
            return
        }
        isGiving = true
        problem = null
        scope.launch {
            try {
                val requestId = Uuid.random().toString()
                when (val reserved = gifts.reserve(picked.months, userId, requestId, storeCode)) {
                    is AppResult.Failure -> {
                        problem = reserved.error.text()
                        haptics.failure()
                    }
                    is AppResult.Success -> {
                        val order = reserved.value
                        when (val result = billing.purchaseGift(picked.months, order)) {
                            is BillingPurchaseResult.Success -> {
                                when (val delivered = gifts.deliver(order, result.jwsRepresentation, storeCode)) {
                                    is AppResult.Success -> {
                                        answer = if (delivered.value.isDelivered) GiftAnswer.Sent else GiftAnswer.Waiting
                                        haptics.success()
                                    }
                                    is AppResult.Failure -> {
                                        problem = delivered.error.text()
                                        haptics.failure()
                                    }
                                }
                            }
                            BillingPurchaseResult.Pending -> answer = GiftAnswer.Waiting
                            BillingPurchaseResult.Cancelled -> Unit
                            BillingPurchaseResult.NotSupported -> problem = Strings.text("membership.android.elsewhere")
                            is BillingPurchaseResult.Failed -> {
                                problem = result.message
                                haptics.failure()
                            }
                        }
                    }
                }
            } finally {
                isGiving = false
            }
        }
    }

    OnvoSheet(
        onDismiss = { if (!isGiving) onDismiss() },
        style = SheetStyle.Tall,
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SheetHeader("", onClose = { if (!isGiving) onDismiss() })
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.page)
                    .padding(bottom = OnvoSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                PlanHero(
                    art = BadgeArtwork.Plus,
                    title = title,
                    text = text,
                    isSealed = answer == GiftAnswer.Sent,
                    person = person,
                    isAboutPage = !isForRoom,
                )
                if (answer == null) {
                    if (prices.isEmpty()) {
                        Column(Modifier.skeleton(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(2) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SkeletonBox(Modifier.weight(1f).height(88.dp), radius = OnvoRadius.xxl)
                                    SkeletonBox(Modifier.weight(1f).height(88.dp), radius = OnvoRadius.xxl)
                                }
                            }
                        }
                    } else {
                        val shortest = prices.firstOrNull()
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            prices.chunked(2).forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { price ->
                                        GiftLengthCard(
                                            price = price,
                                            saving = price.savingPercent(shortest),
                                            isChosen = price == chosen,
                                            enabled = !isGiving,
                                            onClick = {
                                                haptics.select()
                                                selectedMonths = price.months
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    problem?.let { InfoNote(it, icon = OnvoIcon.Alert, tone = NoteTone.Warning) }
                }
            }
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (answer == null) {
                    OnvoButton(
                        title = chosen?.let { tr("gift.buy", "price" to it.displayPrice) } ?: tr("gift.title"),
                        onClick = ::give,
                        icon = OnvoIcon.Gift,
                        size = ButtonSize.Large,
                        fullWidth = true,
                        isLoading = isGiving,
                        enabled = chosen != null && billing.isAvailable,
                    )
                    Text(
                        tr("gift.terms", "name" to person.name),
                        style = OnvoTheme.type.caption,
                        color = OnvoTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    OnvoButton(
                        title = tr("common.done"),
                        onClick = onDismiss,
                        size = ButtonSize.Large,
                        fullWidth = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun GiftLengthCard(
    price: GiftBillingProduct,
    saving: Int?,
    isChosen: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    Column(
        modifier
            .clip(OnvoShape.xxl)
            .background(colors.cardRaised)
            .border(2.dp, if (isChosen) colors.ring else Color.Transparent, OnvoShape.xxl)
            .pressable(enabled = enabled, shape = OnvoShape.xxl, onClick = onClick)
            .padding(OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                giftLengthText(price.months),
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (saving != null) {
                Text(
                    tr("membership.period.off", "percent" to saving),
                    style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onAction,
                    modifier =
                        Modifier
                            .background(colors.action, OnvoShape.pill)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Text(
            price.displayPrice,
            style = OnvoTheme.type.title.tabular(),
            color = colors.text,
            maxLines = 1,
        )
    }
}

@Composable
internal fun giftLengthText(months: Int): String =
    if (months == 12) trPlural("gift.length.year", 1) else trPlural("gift.length.month", months)
