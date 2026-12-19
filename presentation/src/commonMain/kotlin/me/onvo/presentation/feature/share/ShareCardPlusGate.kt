package me.onvo.presentation.feature.share

/**
 * Authorization decision for exporting/sharing a rendered share card.
 */
enum class ShareCardGateResult {
    /** User may export/deliver the card to Instagram, Snapchat, Photos, or system share. */
    Allowed,

    /** Template requires an active onvo Plus subscription; present the Plus paywall. */
    RequiresPlus,
}

/**
 * Policy hook controlling onvo Plus gating for premium share-card templates.
 *
 * All users can preview every template inside `ShareSheet`; gating runs when the user
 * triggers a share/save action. Separating this behind an async interface keeps the
 * shipping client-side UX identical to iOS v3.1.1 while giving the backend a single
 * drop-in enforcement seam (e.g. validating template tier via `POST /v3/shares`).
 */
interface ShareCardExportPolicy {
    suspend fun authorizeExport(
        templateId: String,
        isPremium: Boolean,
        clientPlusActive: Boolean,
    ): ShareCardGateResult
}

/**
 * Default client-side policy: free templates are always allowed; premium templates
 * require [clientPlusActive].
 */
class ClientOnlyShareCardExportPolicy : ShareCardExportPolicy {
    override suspend fun authorizeExport(
        templateId: String,
        isPremium: Boolean,
        clientPlusActive: Boolean,
    ): ShareCardGateResult =
        if (isPremium && !clientPlusActive) {
            ShareCardGateResult.RequiresPlus
        } else {
            ShareCardGateResult.Allowed
        }
}

/**
 * Server-enforced policy hook: runs the fast client check first, and when a premium
 * template passes locally, delegates to [verifyWithServer] (e.g. `POST /v3/shares`
 * entitlement check) before allowing export.
 */
class ServerHookShareCardExportPolicy(
    private val verifyWithServer: suspend (templateId: String) -> Boolean,
) : ShareCardExportPolicy {
    override suspend fun authorizeExport(
        templateId: String,
        isPremium: Boolean,
        clientPlusActive: Boolean,
    ): ShareCardGateResult {
        if (!isPremium) return ShareCardGateResult.Allowed
        if (!clientPlusActive) return ShareCardGateResult.RequiresPlus
        return if (verifyWithServer(templateId)) {
            ShareCardGateResult.Allowed
        } else {
            ShareCardGateResult.RequiresPlus
        }
    }
}
