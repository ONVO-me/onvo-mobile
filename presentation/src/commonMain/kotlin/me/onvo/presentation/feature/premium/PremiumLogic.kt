package me.onvo.presentation.feature.premium

import kotlin.math.roundToLong

/**
 * Subscription plan choices matching iOS `SubscriptionsAPI.Plan` and `StoreKitManager`.
 * Annual is pre-selected on the paywall.
 */
enum class PlusPlan(
    val wire: String,
    val productId: String,
    val fallbackDisplayPrice: String,
) {
    Annual(
        wire = "plus_annual",
        productId = "me.onvo.ONVO.Annual",
        fallbackDisplayPrice = "$59.99",
    ),
    Monthly(
        wire = "plus_monthly",
        productId = "me.onvo.ONVO.Monthly",
        fallbackDisplayPrice = "$5.99",
    ),
}

/**
 * Three paywall states mirroring iOS `PremiumView.ScreenState`:
 *  - [Active]: server confirms `plus_active == true` (sole source of truth).
 *  - [Syncing]: local store reports an entitlement, but server has not confirmed yet.
 *  - [Buy]: neither active nor syncing.
 */
enum class PremiumScreenState {
    Buy,
    Syncing,
    Active,
}

/** Where the "Manage billing" button routes for an active subscriber. */
enum class ManageBillingRoute {
    StripePortal,
    PlatformStore,
}

object PremiumLogic {
    fun resolveScreenState(
        serverPlusActive: Boolean,
        storeEntitled: Boolean,
    ): PremiumScreenState =
        when {
            serverPlusActive -> PremiumScreenState.Active
            storeEntitled -> PremiumScreenState.Syncing
            else -> PremiumScreenState.Buy
        }

    fun resolveManageRoute(provider: String?): ManageBillingRoute =
        if (provider?.equals("stripe", ignoreCase = true) == true) {
            ManageBillingRoute.StripePortal
        } else {
            ManageBillingRoute.PlatformStore
        }

    /**
     * Derives the Annual plan's monthly-equivalent price string from its storefront [displayPrice]
     * (e.g. `"$59.99"` → `"$5.00"`, `"SAR 219.99"` → `"SAR 18.33"`), preserving the storefront's
     * currency prefix/suffix without hardcoding `"$"`. Returns `null` if [displayPrice] cannot be
     * parsed.
     */
    fun annualMonthlyEquivalent(
        displayPrice: String?,
        perMonthSuffix: String,
    ): String? {
        if (displayPrice.isNullOrBlank()) return null
        val match = PRICE_NUMBER_REGEX.find(displayPrice) ?: return null
        val numericRaw = match.value
        val normalized = normalizeNumberString(numericRaw) ?: return null
        val parsed = normalized.toDoubleOrNull() ?: return null
        if (parsed <= 0.0) return null

        val perMonthCents = ((parsed / 12.0) * 100.0).roundToLong()
        val whole = perMonthCents / 100L
        val frac = (perMonthCents % 100L).toString().padStart(2, '0')
        val decimalSep = if (numericRaw.contains(',') && !numericRaw.contains('.')) ',' else '.'
        val formattedNumber = "$whole$decimalSep$frac"

        val prefix = displayPrice.substring(0, match.range.first)
        val suffix = displayPrice.substring(match.range.last + 1)
        return "$prefix$formattedNumber$suffix$perMonthSuffix"
    }

    private fun normalizeNumberString(raw: String): String? {
        val lastDot = raw.lastIndexOf('.')
        val lastComma = raw.lastIndexOf(',')
        return when {
            lastDot >= 0 && lastComma >= 0 -> {
                if (lastDot > lastComma) {
                    raw.replace(",", "")
                } else {
                    raw.replace(".", "").replace(',', '.')
                }
            }
            lastComma >= 0 -> {
                val digitsAfter = raw.length - lastComma - 1
                if (digitsAfter == 2 || digitsAfter == 1) {
                    raw.replace(',', '.')
                } else {
                    raw.replace(",", "")
                }
            }
            else -> raw
        }
    }

    private val PRICE_NUMBER_REGEX = Regex("""\d[\d.,]*""")
}
