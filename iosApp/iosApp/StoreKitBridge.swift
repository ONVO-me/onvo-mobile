import ComposeApp
import CryptoKit
import Foundation
import StoreKit
import UIKit

/// App-scoped StoreKit 2 host registered with Kotlin `IosBillingBridge` at app launch.
///
/// - Listens to `Transaction.updates` from launch so renewals, refunds, and Ask-to-Buy approvals
///   are reconciled automatically.
/// - Products: `me.onvo.ONVO.Monthly` and `me.onvo.ONVO.Annual`.
/// - Sends every verified transaction's JWS (`verification.jwsRepresentation`) to the backend
///   (`POST /v3/subscriptions/apple`) via Kotlin BEFORE calling `await transaction.finish()`.
final class StoreKitBridge: NSObject, IosBillingHost {
    static let shared = StoreKitBridge()

    static let monthlyID = "me.onvo.ONVO.Monthly"
    static let annualID = "me.onvo.ONVO.Annual"
    static let productIDs = [monthlyID, annualID]

    static let giftIDs: [Int: String] = [
        1: "me.onvo.ONVO.Gift.Plus.1",
        3: "me.onvo.ONVO.Gift.Plus.3",
        6: "me.onvo.ONVO.Gift.Plus.6",
        12: "me.onvo.ONVO.Gift.Plus.12",
    ]

    @MainActor private var storeProducts: [Product] = []
    @MainActor private var giftStoreProducts: [String: Product] = [:]
    private var updatesTask: Task<Void, Never>?

    private override init() {
        super.init()
        let isDemo = ProcessInfo.processInfo.arguments.contains("--demo") ||
            ProcessInfo.processInfo.environment["ONVO_DEMO"] == "1"
        if !isDemo {
            updatesTask = listenForTransactions()
        }
    }

    deinit {
        updatesTask?.cancel()
    }

    /// Encodes the onvo user id into a UUID carried by Apple as `appAccountToken`:
    /// - Valid UUID strings (including guest tokens `6F6E766F-6775-4573-...`) pass through directly.
    /// - Numeric `UInt64` IDs match shipping iOS: `00000000-0000-0000-0000-<12-hex-digits>`.
    /// - Non-numeric IDs derive a deterministic RFC 4122 UUID from SHA-256 so linking still works.
    static func accountToken(forUserID id: String?) -> UUID? {
        guard let raw = id?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if let direct = UUID(uuidString: raw) {
            return direct
        }
        if let numeric = UInt64(raw) {
            return UUID(uuidString: "00000000-0000-0000-0000-" + String(format: "%012llx", numeric))
        }
        let digest = Array(SHA256.hash(data: Data("me.onvo.ONVO.account:\(raw)".utf8)))
        var bytes = Array(digest.prefix(16))
        bytes[6] = (bytes[6] & 0x0F) | 0x50 // version 5 style deterministic UUID
        bytes[8] = (bytes[8] & 0x3F) | 0x80 // RFC 4122 variant
        let tuple: uuid_t = (
            bytes[0], bytes[1], bytes[2], bytes[3],
            bytes[4], bytes[5], bytes[6], bytes[7],
            bytes[8], bytes[9], bytes[10], bytes[11],
            bytes[12], bytes[13], bytes[14], bytes[15]
        )
        return UUID(uuid: tuple)
    }

    // MARK: IosBillingHost

    func loadProducts(callback: any IosBillingVoidCallback) {
        Task {
            await self.loadProductsInternal()
            callback.onComplete()
        }
    }

    func loadGiftProducts(callback: any IosBillingVoidCallback) {
        Task {
            await self.loadGiftProductsInternal()
            callback.onComplete()
        }
    }

    func purchaseGift(
        productId: String,
        orderId: String,
        callback: any IosBillingPurchaseCallback
    ) {
        Task {
            if await MainActor.run(body: { self.giftStoreProducts[productId] == nil }) {
                await self.loadGiftProductsInternal()
            }
            guard let product = await MainActor.run(body: { self.giftStoreProducts[productId] }) else {
                callback.onFailed(message: "Gift product not available: \(productId)")
                return
            }
            var options: Set<Product.PurchaseOption> = []
            if let uuid = UUID(uuidString: orderId) {
                options.insert(.appAccountToken(uuid))
            }
            do {
                let result = try await product.purchase(options: options)
                switch result {
                case .success(let verification):
                    guard case .verified(let transaction) = verification else {
                        callback.onFailed(message: "Gift transaction verification failed")
                        return
                    }
                    await transaction.finish()
                    callback.onSuccess(
                        productId: transaction.productID,
                        jwsRepresentation: verification.jwsRepresentation
                    )
                case .pending:
                    callback.onPending()
                case .userCancelled:
                    callback.onCancelled()
                @unknown default:
                    callback.onFailed(message: "Unknown gift purchase result")
                }
            } catch {
                callback.onFailed(message: error.localizedDescription)
            }
        }
    }

    func purchase(
        productId: String,
        userId: String?,
        callback: any IosBillingPurchaseCallback
    ) {
        Task {
            if await MainActor.run(body: { self.storeProducts.isEmpty }) {
                await self.loadProductsInternal()
            }
            guard let product = await MainActor.run(body: {
                self.storeProducts.first(where: { $0.id == productId })
            }) else {
                callback.onFailed(message: "Product not available: \(productId)")
                return
            }

            var options: Set<Product.PurchaseOption> = []
            if let token = Self.accountToken(forUserID: userId) {
                options.insert(.appAccountToken(token))
            }

            do {
                let result = try await product.purchase(options: options)
                switch result {
                case .success(let verification):
                    guard case .verified(let transaction) = verification else {
                        callback.onFailed(message: "App Store transaction verification failed")
                        return
                    }
                    let accepted = await self.verifyAndFinish(verification)
                    let envName = Self.environmentName(transaction.environment)
                    if accepted {
                        await MainActor.run {
                            IosBillingBridge.shared.updateEntitlement(entitled: true, environmentName: envName)
                        }
                    }
                    callback.onSuccess(
                        productId: transaction.productID,
                        jwsRepresentation: verification.jwsRepresentation
                    )
                case .pending:
                    callback.onPending()
                case .userCancelled:
                    callback.onCancelled()
                @unknown default:
                    callback.onFailed(message: "Unknown App Store purchase result")
                }
            } catch {
                callback.onFailed(message: error.localizedDescription)
            }
        }
    }

    func restore(callback: any IosBillingBoolCallback) {
        Task {
            try? await AppStore.sync()
            var restored = false
            for await result in Transaction.currentEntitlements {
                guard case .verified(let transaction) = result,
                      Self.productIDs.contains(transaction.productID),
                      transaction.revocationDate == nil else { continue }
                let envName = Self.environmentName(transaction.environment)
                let accepted = await self.verifyAndFinish(result)
                if accepted {
                    await MainActor.run {
                        IosBillingBridge.shared.updateEntitlement(entitled: true, environmentName: envName)
                    }
                    restored = true
                    break
                }
            }
            if !restored {
                await self.refreshEntitlement()
            }
            callback.onResult(value: restored)
        }
    }

    func showManageSubscriptions(callback: any IosBillingVoidCallback) {
        Task { @MainActor in
            if let scene = UIApplication.shared.connectedScenes
                .first(where: { $0.activationState == .foregroundActive }) as? UIWindowScene {
                try? await AppStore.showManageSubscriptions(in: scene)
            }
            callback.onComplete()
        }
    }

    func reconcilePendingEntitlements(callback: any IosBillingVoidCallback) {
        Task {
            await self.reconcileInternal()
            callback.onComplete()
        }
    }

    func reconcileInBackground() {
        Task {
            await self.reconcileInternal()
        }
    }

    // MARK: Internal StoreKit 2 flows

    private func loadProductsInternal() async {
        do {
            let loaded = try await Product.products(for: Self.productIDs)
                .sorted { $0.price < $1.price }
            let mapped = loaded.map { product in
                BillingProduct(
                    id: product.id,
                    displayName: product.displayName,
                    productDescription: product.description,
                    displayPrice: product.displayPrice,
                    period: product.id == Self.annualID ? BillingPeriod.annual : BillingPeriod.monthly,
                    offerToken: nil
                )
            }
            await MainActor.run {
                self.storeProducts = loaded
                IosBillingBridge.shared.updateProducts(products: mapped, loadFailed: mapped.isEmpty)
            }
        } catch {
            await MainActor.run {
                IosBillingBridge.shared.updateProducts(products: [], loadFailed: true)
            }
        }
        await refreshEntitlement()
    }

    private func loadGiftProductsInternal() async {
        do {
            let loaded = try await Product.products(for: Array(Self.giftIDs.values))
            var byId: [String: Product] = [:]
            var mapped: [GiftBillingProduct] = []
            for product in loaded {
                byId[product.id] = product
                if let months = Self.giftIDs.first(where: { $0.value == product.id })?.key {
                    let micros = NSDecimalNumber(decimal: product.price * 1_000_000).int64Value
                    mapped.append(
                        GiftBillingProduct(
                            months: Int32(months),
                            productId: product.id,
                            displayPrice: product.displayPrice,
                            priceMicros: micros
                        )
                    )
                }
            }
            let finalById = byId
            let finalMapped = mapped
            await MainActor.run {
                self.giftStoreProducts = finalById
                IosBillingBridge.shared.updateGiftProducts(products: finalMapped)
            }
        } catch {
            // Keep existing list on transient StoreKit errors.
        }
    }

    private func reconcileInternal() async {
        for await result in Transaction.unfinished {
            guard case .verified(let transaction) = result,
                  Self.productIDs.contains(transaction.productID) else { continue }
            _ = await verifyAndFinish(result)
        }
        for await result in Transaction.currentEntitlements {
            guard case .verified(let transaction) = result,
                  Self.productIDs.contains(transaction.productID),
                  transaction.revocationDate == nil else { continue }
            _ = await verifyAndFinish(result)
        }
        await refreshEntitlement()
    }

    private func refreshEntitlement() async {
        for await result in Transaction.currentEntitlements {
            if case .verified(let transaction) = result,
               Self.productIDs.contains(transaction.productID),
               transaction.revocationDate == nil {
                let envName = Self.environmentName(transaction.environment)
                await MainActor.run {
                    IosBillingBridge.shared.updateEntitlement(entitled: true, environmentName: envName)
                }
                return
            }
        }
        await MainActor.run {
            IosBillingBridge.shared.updateEntitlement(entitled: false, environmentName: nil)
        }
    }

    private func listenForTransactions() -> Task<Void, Never> {
        Task.detached { [weak self] in
            for await result in Transaction.updates {
                guard let self else { return }
                guard case .verified(let transaction) = result,
                      Self.productIDs.contains(transaction.productID) else { continue }
                _ = await self.verifyAndFinish(result)
                await self.refreshEntitlement()
            }
        }
    }

    /// Sends the JWS to Kotlin (`POST subscriptions/apple`) and ONLY finishes the StoreKit
    /// transaction after the backend confirms with 2xx.
    @discardableResult
    private func verifyAndFinish(_ verification: VerificationResult<Transaction>) async -> Bool {
        guard case .verified(let transaction) = verification else { return false }
        let accepted: Bool = await withCheckedContinuation { continuation in
            let callback = BoolContinuationCallback { value in
                continuation.resume(returning: value)
            }
            IosBillingBridge.shared.verifyJws(
                jwsRepresentation: verification.jwsRepresentation,
                callback: callback
            )
        }
        if accepted {
            await transaction.finish()
        }
        return accepted
    }

    private static func environmentName(_ environment: AppStore.Environment) -> String {
        if environment == .production { return "production" }
        if environment == .sandbox { return "sandbox" }
        if environment == .xcode { return "xcode" }
        return "unknown"
    }
}

private final class BoolContinuationCallback: NSObject, IosBillingBoolCallback {
    private let lock = NSLock()
    private var handler: ((Bool) -> Void)?

    init(_ handler: @escaping (Bool) -> Void) {
        self.handler = handler
    }

    func onResult(value: Bool) {
        lock.lock()
        let fn = handler
        handler = nil
        lock.unlock()
        fn?(value)
    }
}
