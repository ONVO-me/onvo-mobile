package me.onvo.ui.feature.premium

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import me.onvo.core.time.RelativeTime
import me.onvo.platform.system.Haptics
import me.onvo.presentation.feature.premium.PlusPlan
import me.onvo.presentation.feature.premium.PremiumEffect
import me.onvo.presentation.feature.premium.PremiumLogic
import me.onvo.presentation.feature.premium.PremiumScreenState
import me.onvo.presentation.feature.premium.PremiumUiState
import me.onvo.presentation.feature.premium.PremiumViewModel
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.feature.settings.OgLinkCardRoot
import me.onvo.ui.feature.settings.SettingsGroupCard
import me.onvo.ui.feature.settings.SettingsNavRow
import me.onvo.ui.feature.settings.SettingsScaffold
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoGlassButton
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlass
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * onvo Plus screen (ports iOS `PremiumView.swift`):
 * - Hero with 88dp brand-gradient crown tile, glass rim, brand bloom, and one-shot entrance.
 * - Three states: [PremiumScreenState.Active], [PremiumScreenState.Syncing], [PremiumScreenState.Buy].
 * - Annual pre-selected with floating "Best value" pill and live monthly-equivalent price anchor.
 * - Restore Purchases button (required by Apple App Review Guideline 3.1.1).
 * - Manage billing (StoreKit 2 sheet on iOS, Stripe billing portal fallback when `provider == "stripe"`).
 * - Exposes the Custom Link Card (OG) editor directly under Plus (previously orphaned on iOS).
 */
@Composable
fun PremiumRoot(
    onBack: (() -> Unit)? = null,
    onOpenOgLinkCard: (() -> Unit)? = null,
    viewModel: PremiumViewModel = koinViewModel(),
) {
    var inlineOgEditor by remember { mutableStateOf(false) }
    val state by viewModel.state.collectAsStateWithLifecycle()

    if (inlineOgEditor) {
        OgLinkCardRoot(
            plusActive = state.isActive,
            onBack = { inlineOgEditor = false },
            onOpenPremium = { inlineOgEditor = false },
        )
        return
    }

    val haptics: Haptics = koinInject()
    val uriHandler = LocalUriHandler.current
    val locale = LocalAppLocale.current
    var appeared by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        appeared = true
        viewModel.load()
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            PremiumEffect.Activated -> onBack?.invoke()
            is PremiumEffect.OpenUrl -> uriHandler.openUri(effect.url)
            is PremiumEffect.ErrorKey -> ToastCenter.error(trNow(effect.key))
        }
    }

    SettingsScaffold(
        title = "",
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PremiumHero(appeared = appeared)

            AnimatedContent(
                targetState = state.screenState,
                transitionSpec = {
                    (fadeIn() + slideInVertically { it / 4 }) togetherWith
                        (fadeOut() + slideOutVertically { it / 4 })
                },
                label = "premiumStateRegion",
            ) { screenState ->
                when (screenState) {
                    PremiumScreenState.Active ->
                        ActiveSubscriptionCard(
                            state = state,
                            localeCode = locale.code,
                            onManage = { viewModel.manage() },
                        )
                    PremiumScreenState.Syncing ->
                        SyncingSubscriptionCard(
                            working = state.working,
                            onSyncNow = {
                                haptics.light()
                                viewModel.syncNow()
                            },
                        )
                    PremiumScreenState.Buy ->
                        BuySubscriptionRegion(
                            state = state,
                            appeared = appeared,
                            onSelectPlan = { plan ->
                                haptics.selection()
                                viewModel.selectPlan(plan)
                            },
                            onSubscribe = {
                                haptics.light()
                                viewModel.subscribe()
                            },
                            onRestore = { viewModel.restore() },
                        )
                }
            }

            // Custom Link Card (OG) entry point under Plus (replaces iOS dead/orphaned editor)
            SettingsGroupCard {
                SettingsNavRow(
                    title = tr("premium.linkCard.title"),
                    subtitle = tr("premium.linkCard.desc"),
                    cupertinoIcon = CupertinoIcons.link,
                    iconTint = OnvoColor.brand,
                    onClick = {
                        if (onOpenOgLinkCard != null) {
                            onOpenOgLinkCard()
                        } else {
                            inlineOgEditor = true
                        }
                    },
                )
            }

            PremiumFeatureList()

            Spacer(Modifier.height(OnvoSpacing.md))
        }
    }
}

/**
 * Self-contained onvo Plus upsell bottom sheet (ports iOS `PremiumSheet`), reusable by any
 * Plus-gated surface (sender hints, unsend, premium share cards).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumSheet(
    onDismiss: () -> Unit,
    onOpenOgLinkCard: (() -> Unit)? = null,
) {
    val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = true)
    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemGroupedBackground,
    ) {
        Box(Modifier.fillMaxSize()) {
            PremiumRoot(
                onBack = onDismiss,
                onOpenOgLinkCard = onOpenOgLinkCard,
            )
        }
    }
}

@Composable
private fun PremiumHero(appeared: Boolean) {
    val tileScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.92f,
        animationSpec = tween(durationMillis = 450),
        label = "premiumHeroScale",
    )
    val bloomAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "premiumBloomAlpha",
    )

    val titleRaw = tr("premium.title")
    val formattedTitle =
        remember(titleRaw) {
            Regex("onvo", RegexOption.IGNORE_CASE).replace(titleRaw, "ONVO")
        }

    Box(
        modifier = Modifier.fillMaxWidth().padding(top = OnvoSpacing.lg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier =
                Modifier
                    .size(240.dp)
                    .offset(y = (-20).dp)
                    .alpha(bloomAlpha)
                    .blur(60.dp)
                    .clip(CircleShape)
                    .background(OnvoColor.brandGlow),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            val tileShape = RoundedCornerShape(OnvoRadius.xxl)
            Box(
                modifier =
                    Modifier
                        .scale(tileScale)
                        .size(88.dp)
                        .shadow(
                            elevation = 16.dp,
                            shape = tileShape,
                            ambientColor = OnvoColor.brand.copy(alpha = 0.5f),
                            spotColor = OnvoColor.brand.copy(alpha = 0.5f),
                        )
                        .clip(tileShape)
                        .background(OnvoColor.brandGradient)
                        .border(
                            width = 1.dp,
                            brush =
                                Brush.linearGradient(
                                    colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                                    start = Offset.Zero,
                                    end = Offset(120f, 120f),
                                ),
                            shape = tileShape,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                CrownGlyph(modifier = Modifier.size(40.dp), color = Color.White)
            }

            Text(
                text = formattedTitle,
                style = OnvoFont.largeTitle.copy(fontWeight = FontWeight.Bold),
                color = OnvoColor.label,
                textAlign = TextAlign.Center,
            )
            Text(
                text = tr("premium.tagline"),
                style = OnvoFont.headline.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.brand,
                textAlign = TextAlign.Center,
            )
            Text(
                text = tr("premium.subtitle"),
                style = OnvoFont.subheadline,
                color = OnvoColor.secondaryLabel,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun BuySubscriptionRegion(
    state: PremiumUiState,
    appeared: Boolean,
    onSelectPlan: (PlusPlan) -> Unit,
    onSubscribe: () -> Unit,
    onRestore: () -> Unit,
) {
    val pillScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.8f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 247f),
        label = "bestValuePillScale",
    )
    val perMonth = tr("premium.perMonth")
    val perYear = tr("premium.perYear")
    val annualMonthly =
        if (state.productFor(PlusPlan.Annual) != null) {
            PremiumLogic.annualMonthlyEquivalent(
                displayPrice = state.displayPrice(PlusPlan.Annual),
                perMonthSuffix = perMonth,
            )
        } else {
            null
        }
    val ctaLabel =
        when {
            state.working -> tr("premium.subscribing")
            state.productFor(state.selectedPlan) == null -> tr("premium.subscribe")
            else -> {
                val unit = if (state.selectedPlan == PlusPlan.Monthly) perMonth else perYear
                "${tr("premium.subscribe")} · ${state.displayPrice(state.selectedPlan)}$unit"
            }
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!state.storeAvailable) {
            // Android / Desktop status-only notice
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(OnvoRadius.xl))
                        .background(OnvoColor.secondarySystemGroupedBackground)
                        .padding(OnvoSpacing.lg),
            ) {
                Text(
                    text = tr("premium.androidStatusNote"),
                    style = OnvoFont.subheadline,
                    color = OnvoColor.secondaryLabel,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(top = OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            Box(Modifier.fillMaxWidth()) {
                PlanOptionCard(
                    title = tr("premium.planAnnual"),
                    unit = perYear,
                    note = tr("premium.annualNote"),
                    price = state.displayPrice(PlusPlan.Annual),
                    monthlyEquivalent = annualMonthly,
                    selected = state.selectedPlan == PlusPlan.Annual,
                    onClick = { onSelectPlan(PlusPlan.Annual) },
                )
                Text(
                    text = tr("premium.bestValue"),
                    style = OnvoFont.caption2.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-OnvoSpacing.md), y = (-10).dp)
                            .scale(pillScale)
                            .clip(CircleShape)
                            .background(OnvoColor.brandGradient)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            PlanOptionCard(
                title = tr("premium.planMonthly"),
                unit = perMonth,
                note = null,
                price = state.displayPrice(PlusPlan.Monthly),
                monthlyEquivalent = null,
                selected = state.selectedPlan == PlusPlan.Monthly,
                onClick = { onSelectPlan(PlusPlan.Monthly) },
            )

            OnvoGlassButton(
                onClick = onSubscribe,
                variant = GlassVariant.Tinted(OnvoColor.brand),
                enabled = state.canSubscribe,
                paddingVertical = 14.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.working) {
                    AdaptiveCircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                    )
                }
                Text(
                    text = ctaLabel,
                    style = OnvoFont.headline.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.lockFill,
                size = 11.dp,
                tint = OnvoColor.secondaryLabel,
            )
            Text(
                text = tr("premium.secure"),
                style = OnvoFont.caption2,
                color = OnvoColor.secondaryLabel,
                textAlign = TextAlign.Center,
            )
        }

        if (state.storeAvailable) {
            TextButton(
                onClick = onRestore,
                enabled = !state.working,
            ) {
                Text(
                    text = tr("premium.restore"),
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
    }
}

@Composable
private fun PlanOptionCard(
    title: String,
    unit: String,
    note: String?,
    price: String,
    monthlyEquivalent: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(OnvoRadius.xl)
    val radioScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 385f),
        label = "planRadioScale",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (selected) {
                        Modifier.shadow(
                            elevation = 10.dp,
                            shape = cardShape,
                            ambientColor = OnvoColor.brand.copy(alpha = 0.22f),
                            spotColor = OnvoColor.brand.copy(alpha = 0.22f),
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(cardShape)
                .background(OnvoColor.secondarySystemGroupedBackground)
                .border(
                    width = if (selected) 2.dp else 0.dp,
                    color = if (selected) OnvoColor.brand else Color.Transparent,
                    shape = cardShape,
                )
                .clickable(role = Role.RadioButton, onClick = onClick)
                .padding(OnvoSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Box(
            modifier =
                Modifier
                    .size(22.dp)
                    .border(
                        width = 2.dp,
                        color = if (selected) OnvoColor.brand else OnvoColor.tertiaryLabel,
                        shape = CircleShape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(12.dp)
                        .scale(radioScale)
                        .alpha(radioScale)
                        .clip(CircleShape)
                        .background(OnvoColor.brand),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.label,
            )
            if (!note.isNullOrBlank()) {
                Text(
                    text = note,
                    style = OnvoFont.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.brand,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = price,
                    style = OnvoFont.title3.copy(fontWeight = FontWeight.Bold),
                    color = OnvoColor.label,
                )
                Text(
                    text = unit,
                    style = OnvoFont.caption1,
                    color = OnvoColor.secondaryLabel,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            if (!monthlyEquivalent.isNullOrBlank()) {
                Text(
                    text = monthlyEquivalent,
                    style = OnvoFont.caption2,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
    }
}

@Composable
private fun ActiveSubscriptionCard(
    state: PremiumUiState,
    localeCode: String,
    onManage: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .onvoGlass(
                    variant = GlassVariant.Tinted(OnvoColor.brand),
                    shape = RoundedCornerShape(OnvoRadius.xxl),
                )
                .padding(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(CircleShape).background(OnvoColor.brandGradient),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.checkmarkSealFill,
                size = 26.dp,
                tint = Color.White,
            )
        }
        Text(
            text = tr("premium.activeTitle"),
            style = OnvoFont.title3.copy(fontWeight = FontWeight.Bold),
            color = OnvoColor.label,
            textAlign = TextAlign.Center,
        )
        val status = state.status
        status?.currentPeriodEnd?.takeIf { it.isNotBlank() }?.let { endIso ->
            val dateText = RelativeTime.short(iso = endIso, locale = localeCode)
            val key =
                if (status.state == "canceled") {
                    "premium.activeCancelled"
                } else {
                    "premium.activeRenew"
                }
            Text(
                text = tr(key, "date" to dateText),
                style = OnvoFont.footnote,
                color = OnvoColor.secondaryLabel,
            )
        }
        OnvoGlassButton(
            onClick = onManage,
            variant = GlassVariant.Regular,
        ) {
            Text(
                text = tr("premium.manage"),
                style = OnvoFont.callout.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.label,
            )
        }
    }
}

@Composable
private fun SyncingSubscriptionCard(
    working: Boolean,
    onSyncNow: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .onvoGlass(
                    variant = GlassVariant.Regular,
                    shape = RoundedCornerShape(OnvoRadius.xxl),
                )
                .padding(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(CircleShape).background(OnvoColor.tertiarySystemFill),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.arrow2Circlepath,
                size = 24.dp,
                tint = OnvoColor.secondaryLabel,
            )
        }
        Text(
            text = tr("premium.syncTitle"),
            style = OnvoFont.headline,
            color = OnvoColor.label,
            textAlign = TextAlign.Center,
        )
        Text(
            text = tr("premium.syncBody"),
            style = OnvoFont.footnote,
            color = OnvoColor.secondaryLabel,
            textAlign = TextAlign.Center,
        )
        OnvoGlassButton(
            onClick = onSyncNow,
            variant = GlassVariant.Tinted(OnvoColor.brand),
            enabled = !working,
        ) {
            Text(
                text = if (working) tr("premium.subscribing") else tr("premium.syncRetry"),
                style = OnvoFont.callout.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun PremiumFeatureList() {
    val features =
        listOf(
            Triple(CupertinoIcons.checkmarkSealFill, "premium.feature.verified", "premium.feature.verifiedDesc"),
            Triple(CupertinoIcons.eyeFill, "premium.feature.senderHint", "premium.feature.senderHintDesc"),
            Triple(CupertinoIcons.link, "premium.feature.linkCard", "premium.feature.linkCardDesc"),
            Triple(CupertinoIcons.arrowUturnLeft, "premium.feature.unsend", "premium.feature.unsendDesc"),
            Triple(CupertinoIcons.chatBubbleFill, "premium.feature.readReceipts", "premium.feature.readReceiptsDesc"),
        )

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnvoRadius.xxl))
                .background(OnvoColor.secondarySystemGroupedBackground),
    ) {
        features.forEachIndexed { index, (iconCode, titleKey, descKey) ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(OnvoRadius.md))
                            .background(OnvoColor.brand.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CupertinoIcon(
                        iconCode = iconCode,
                        size = 15.dp,
                        tint = OnvoColor.brand,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr(titleKey),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.label,
                    )
                    Text(
                        text = tr(descKey),
                        style = OnvoFont.footnote,
                        color = OnvoColor.secondaryLabel,
                    )
                }
            }
            if (index < features.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = OnvoSpacing.lg + 30.dp + OnvoSpacing.md),
                    thickness = 0.5.dp,
                    color = OnvoColor.separator,
                )
            }
        }
    }
}

/** Crisp vector crown matching SF Symbol `crown.fill` for the 88dp hero tile. */
@Composable
private fun CrownGlyph(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path =
            Path().apply {
                moveTo(w * 0.12f, h * 0.78f)
                lineTo(w * 0.08f, h * 0.30f)
                lineTo(w * 0.32f, h * 0.50f)
                lineTo(w * 0.50f, h * 0.18f)
                lineTo(w * 0.68f, h * 0.50f)
                lineTo(w * 0.92f, h * 0.30f)
                lineTo(w * 0.88f, h * 0.78f)
                close()
            }
        drawPath(path = path, color = color)
        drawCircle(color = color, radius = w * 0.055f, center = Offset(w * 0.08f, h * 0.24f))
        drawCircle(color = color, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.13f))
        drawCircle(color = color, radius = w * 0.055f, center = Offset(w * 0.92f, h * 0.24f))
    }
}
