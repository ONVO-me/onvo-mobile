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
import platform.CoreFoundation.CFBridgingRelease
import platform.CoreFoundation.CFBridgingRetain
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecSuccess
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

/** Dedicated Keychain service so clearing secure storage can never touch unrelated or legacy items. */
internal const val SECURE_KEYCHAIN_SERVICE = "me.onvo.secure"

/**
 * Direct Keychain-backed [SecureStorage] (`kSecClassGenericPassword`, service `"me.onvo.secure"`)
 * with explicit `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` so background refresh works
 * while secrets never leave the device or enter iCloud backups.
 */
class IosKeychainStorage(
    private val service: String = SECURE_KEYCHAIN_SERVICE,
) : SecureStorage {
    override fun putString(
        key: String,
        value: String,
    ) {
        val data = value.encodeToByteArray().toNSData()
        val baseEntries =
            listOf(
                CfEntry.Raw(kSecClass, kSecClassGenericPassword),
                CfEntry.Obj(kSecAttrService, service),
                CfEntry.Obj(kSecAttrAccount, key),
            )
        val exists =
            withCfDictionary(baseEntries) { query ->
                SecItemCopyMatching(query, null) == errSecSuccess
            }
        if (exists) {
            val updateEntries =
                listOf(
                    CfEntry.Obj(kSecValueData, data),
                    CfEntry.Raw(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly),
                )
            withCfDictionary(baseEntries) { query ->
                withCfDictionary(updateEntries) { attrs ->
                    SecItemUpdate(query, attrs)
                }
            }
        } else {
            val addEntries =
                baseEntries +
                    listOf(
                        CfEntry.Obj(kSecValueData, data),
                        CfEntry.Raw(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly),
                    )
            withCfDictionary(addEntries) { attrs ->
                SecItemAdd(attrs, null)
            }
        }
    }

    override fun getString(key: String): String? = readKeychainString(service = service, account = key)

    override fun remove(key: String) {
        withCfDictionary(
            listOf(
                CfEntry.Raw(kSecClass, kSecClassGenericPassword),
                CfEntry.Obj(kSecAttrService, service),
                CfEntry.Obj(kSecAttrAccount, key),
            ),
        ) { query ->
            SecItemDelete(query)
        }
    }

    override fun clear() {
        withCfDictionary(
            listOf(
                CfEntry.Raw(kSecClass, kSecClassGenericPassword),
                CfEntry.Obj(kSecAttrService, service),
            ),
        ) { query ->
            SecItemDelete(query)
        }
    }

    override fun contains(key: String): Boolean = withCfDictionary(
        listOf(
            CfEntry.Raw(kSecClass, kSecClassGenericPassword),
            CfEntry.Obj(kSecAttrService, service),
            CfEntry.Obj(kSecAttrAccount, key),
        ),
    ) { query ->
        SecItemCopyMatching(query, null) == errSecSuccess
    }
}

internal fun readKeychainString(
    service: String,
    account: String,
): String? = memScoped {
    val resultPtr = alloc<CFTypeRefVar>()
    val status =
        withCfDictionary(
            listOf(
                CfEntry.Raw(kSecClass, kSecClassGenericPassword),
                CfEntry.Obj(kSecAttrService, service),
                CfEntry.Obj(kSecAttrAccount, account),
                CfEntry.Raw(kSecReturnData, kCFBooleanTrue),
                CfEntry.Raw(kSecMatchLimit, kSecMatchLimitOne),
            ),
        ) { query ->
            SecItemCopyMatching(query, resultPtr.ptr)
        }
    if (status != errSecSuccess) return@memScoped null
    val data = CFBridgingRelease(resultPtr.value) as? NSData ?: return@memScoped null
    data.toByteArray().decodeToString()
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
