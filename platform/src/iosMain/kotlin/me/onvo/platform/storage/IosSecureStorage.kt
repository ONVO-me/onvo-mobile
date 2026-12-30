@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.storage

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSLock
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecMissingEntitlement
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessGroup
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy

internal const val SECURE_KEYCHAIN_SERVICE = "me.onvo.secure"

private fun sharedAccessGroup(): String? =
    (NSBundle.mainBundle.objectForInfoDictionaryKey("OnvoSharedGroup") as? String)
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.contains("$(") }

/**
 * Shared process-wide read-through cache for the default [SECURE_KEYCHAIN_SERVICE] so hot auth
 * token reads (`accessToken`, `refreshToken`, `vuse`, `anonToken`, `device_fingerprint`) hit
 * memory in O(1) instead of issuing synchronous `SecItemCopyMatching` XPC calls to `securityd`.
 */
private object DefaultKeychainCache {
    val lock = NSLock()
    val entries = HashMap<String, String?>(16)
    var writeGeneration: Long = 0L
    var entitlementUnavailable: Boolean = false
}

/** Pre-warms hot Keychain entries off the main thread during iOS app startup. */
object IosKeychainWarmup {
    private val startupKeys =
        listOf(
            "accessToken",
            "refreshToken",
            "vuse",
            "guestToken",
            "guestVuse",
            "play.guest",
            "device_fingerprint",
        )

    fun warmUp(storage: SecureStorage = IosKeychainStorage()) {
        for (key in startupKeys) {
            storage.getString(key)
        }
    }
}

class IosKeychainStorage(
    private val service: String = SECURE_KEYCHAIN_SERVICE,
    private val accessGroup: String? = sharedAccessGroup(),
) : SecureStorage {
    private val usesSharedCache = service == SECURE_KEYCHAIN_SERVICE
    private val localLock = NSLock()
    private val localCache = HashMap<String, String?>(8)
    private var localWriteGeneration: Long = 0L
    private var localEntitlementUnavailable = false

    private inline fun <T> withLock(block: () -> T): T {
        val lock = if (usesSharedCache) DefaultKeychainCache.lock else localLock
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }

    private fun cacheMap(): HashMap<String, String?> = if (usesSharedCache) DefaultKeychainCache.entries else localCache

    private fun isEntitlementUnavailable(): Boolean =
        if (usesSharedCache) DefaultKeychainCache.entitlementUnavailable else localEntitlementUnavailable

    private fun markEntitlementUnavailable() {
        if (usesSharedCache) DefaultKeychainCache.entitlementUnavailable = true else localEntitlementUnavailable = true
    }

    private fun shouldUseGroup(): Boolean = accessGroup != null && !isEntitlementUnavailable()

    private fun baseEntries(
        key: String?,
        includeGroup: Boolean,
    ): List<CfEntry> =
        buildList {
            add(CfEntry.Raw(kSecClass, kSecClassGenericPassword))
            add(CfEntry.Obj(kSecAttrService, service))
            if (key != null) add(CfEntry.Obj(kSecAttrAccount, key))
            if (includeGroup && accessGroup != null) add(CfEntry.Obj(kSecAttrAccessGroup, accessGroup))
        }

    private fun generation(): Long = if (usesSharedCache) DefaultKeychainCache.writeGeneration else localWriteGeneration

    private fun bumpGeneration() {
        if (usesSharedCache) DefaultKeychainCache.writeGeneration++ else localWriteGeneration++
    }

    override fun putString(
        key: String,
        value: String,
    ) {
        val data = value.encodeToByteArray().toNSData()
        val tryGroup = withLock { shouldUseGroup() }
        val status = putWithGroup(key, data, includeGroup = tryGroup)
        // Unsigned/simulator Linux builds may lack keychain-access-groups entitlement (-34018): fall back cleanly.
        if (status == errSecMissingEntitlement && tryGroup) {
            withLock { markEntitlementUnavailable() }
            putWithGroup(key, data, includeGroup = false)
        }
        withLock {
            bumpGeneration()
            cacheMap()[key] = value
        }
    }

    private fun putWithGroup(
        key: String,
        data: NSData,
        includeGroup: Boolean,
    ): Int {
        val base = baseEntries(key, includeGroup)
        val updateEntries =
            listOf(
                CfEntry.Obj(kSecValueData, data),
                CfEntry.Raw(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly),
            )
        // Update directly first (1 XPC round-trip on token refresh); fall back to Add only on miss.
        val updated =
            withCfDictionary(base) { query ->
                withCfDictionary(updateEntries) { attrs ->
                    SecItemUpdate(query, attrs)
                }
            }
        if (updated != errSecItemNotFound) return updated
        val addEntries = base + updateEntries
        return withCfDictionary(addEntries) { attrs ->
            SecItemAdd(attrs, null)
        }
    }

    override fun getString(key: String): String? {
        val readGen =
            withLock {
                val map = cacheMap()
                if (map.containsKey(key)) return map[key]
                generation()
            }
        val tryGroup = withLock { shouldUseGroup() }
        val value =
            if (tryGroup) {
                val (status, found) = readKeychainEntry(service = service, account = key, accessGroup = accessGroup)
                if (status == errSecMissingEntitlement) {
                    withLock { markEntitlementUnavailable() }
                    readKeychainString(service = service, account = key, accessGroup = null)
                } else {
                    found ?: readKeychainString(service = service, account = key, accessGroup = null)
                }
            } else {
                readKeychainString(service = service, account = key, accessGroup = null)
            }
        return withLock {
            val map = cacheMap()
            // Do not populate stale pre-write reads after a concurrent put/remove/clear.
            if (generation() == readGen && !map.containsKey(key)) {
                map[key] = value
                value
            } else if (map.containsKey(key)) {
                map[key]
            } else {
                value
            }
        }
    }

    override fun remove(key: String) {
        if (withLock { shouldUseGroup() }) {
            val status = withCfDictionary(baseEntries(key, includeGroup = true)) { SecItemDelete(it) }
            if (status == errSecMissingEntitlement) withLock { markEntitlementUnavailable() }
        }
        withCfDictionary(baseEntries(key, includeGroup = false)) { SecItemDelete(it) }
        withLock {
            bumpGeneration()
            cacheMap()[key] = null
        }
    }

    override fun clear() {
        if (withLock { shouldUseGroup() }) {
            val status = withCfDictionary(baseEntries(key = null, includeGroup = true)) { SecItemDelete(it) }
            if (status == errSecMissingEntitlement) withLock { markEntitlementUnavailable() }
        }
        withCfDictionary(baseEntries(key = null, includeGroup = false)) { SecItemDelete(it) }
        withLock {
            bumpGeneration()
            cacheMap().clear()
        }
    }

    override fun contains(key: String): Boolean = getString(key) != null
}

internal fun readKeychainString(
    service: String,
    account: String,
    accessGroup: String? = null,
): String? = readKeychainEntry(service = service, account = account, accessGroup = accessGroup).second

private fun readKeychainEntry(
    service: String,
    account: String,
    accessGroup: String? = null,
): Pair<Int, String?> = memScoped {
    val resultPtr = alloc<CFTypeRefVar>()
    val entries =
        buildList {
            add(CfEntry.Raw(kSecClass, kSecClassGenericPassword))
            add(CfEntry.Obj(kSecAttrService, service))
            add(CfEntry.Obj(kSecAttrAccount, account))
            if (accessGroup != null) add(CfEntry.Obj(kSecAttrAccessGroup, accessGroup))
            add(CfEntry.Raw(kSecReturnData, kCFBooleanTrue))
            add(CfEntry.Raw(kSecMatchLimit, kSecMatchLimitOne))
        }
    val status = withCfDictionary(entries) { query -> SecItemCopyMatching(query, resultPtr.ptr) }
    if (status != errSecSuccess) return@memScoped status to null
    val data = CFBridgingRelease(resultPtr.value) as? NSData ?: return@memScoped status to null
    status to data.toByteArray().decodeToString()
}

private sealed interface CfEntry {
    val key: CFTypeRef?

    data class Raw(
        override val key: CFTypeRef?,
        val value: CFTypeRef?,
    ) : CfEntry

    data class Obj(
        override val key: CFTypeRef?,
        val value: Any,
    ) : CfEntry
}

private inline fun <T> withCfDictionary(
    entries: List<CfEntry>,
    block: (CFDictionaryRef?) -> T,
): T {
    val dict = CFDictionaryCreateMutable(null, entries.size.toLong(), null, null)
    val retained = mutableListOf<CFTypeRef>()
    try {
        for (entry in entries) {
            val key = entry.key ?: continue
            val cfVal: CFTypeRef? =
                when (entry) {
                    is CfEntry.Raw -> entry.value
                    is CfEntry.Obj -> CFBridgingRetain(entry.value)?.also { retained.add(it) }
                }
            if (cfVal != null) {
                CFDictionaryAddValue(dict, key, cfVal)
            }
        }
        return block(dict)
    } finally {
        retained.forEach { CFRelease(it) }
        if (dict != null) CFRelease(dict)
    }
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return memScoped {
        NSData.create(bytes = allocArrayOf(this@toNSData), length = size.toULong())
    }
}

private fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return out
}

actual class SecureStorageFactory {
    actual fun create(): SecureStorage = IosKeychainStorage()
}
