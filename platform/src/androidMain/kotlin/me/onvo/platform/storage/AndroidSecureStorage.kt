package me.onvo.platform.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import me.onvo.platform.AppContextHolder

private const val PREFS_NAME = "onvo.secure"

class AndroidSecureStorage : SecureStorage {
    private fun loadState(): LoadedState = SharedPrefsHost.awaitLoaded()

    override fun putString(
        key: String,
        value: String,
    ) {
        val state = loadState()
        synchronized(state.writeLock) {
            state.cache[key] = value
            state.prefs?.edit()?.putString(key, value)?.apply()
        }
    }

    override fun getString(key: String): String? = loadState().cache[key]

    override fun remove(key: String) {
        val state = loadState()
        synchronized(state.writeLock) {
            state.cache.remove(key)
            state.prefs?.edit()?.remove(key)?.apply()
        }
    }

    override fun clear() {
        val state = loadState()
        synchronized(state.writeLock) {
            state.cache.clear()
            state.prefs?.edit()?.clear()?.apply()
        }
    }

    override fun contains(key: String): Boolean = loadState().cache.containsKey(key)

    private class LoadedState(
        val prefs: SharedPreferences?,
        val cache: ConcurrentHashMap<String, String>,
    ) {
        val writeLock = Any()
    }

    /**
     * Single-flight background initializer + read-through cache for [EncryptedSharedPreferences].
     * Calling [warmUpAsync] at the start of `Application.onCreate` moves KeyStore Binder IPC,
     * Tink AES256-GCM keyset setup, and initial XML decryption onto [Dispatchers.IO] in parallel
     * with Koin startup, eliminating ~120–250 ms of cold-start main-thread blocking and making
     * subsequent token lookups O(1) lock-free RAM reads without risking races on write/logout.
     */
    companion object SharedPrefsHost {
        private val warmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val futureRef = AtomicReference<CompletableFuture<LoadedState>?>(null)

        fun warmUpAsync(context: Context) {
            val app = context.applicationContext
            val created = CompletableFuture<LoadedState>()
            if (!futureRef.compareAndSet(null, created)) return
            warmScope.launch {
                val loaded =
                    try {
                        initEncryptedPrefs(app)
                    } catch (_: Throwable) {
                        LoadedState(null, ConcurrentHashMap())
                    }
                created.complete(loaded)
            }
        }

        private fun awaitLoaded(): LoadedState {
            val existing = futureRef.get()
            if (existing != null) return existing.join()
            val app = AppContextHolder.require().applicationContext
            val created = CompletableFuture<LoadedState>()
            if (futureRef.compareAndSet(null, created)) {
                val loaded = initEncryptedPrefs(app)
                created.complete(loaded)
                return loaded
            }
            return futureRef.get()!!.join()
        }

        private fun initEncryptedPrefs(context: Context): LoadedState {
            // M42: in-memory cache fallback if EncryptedSharedPreferences cannot be created even
            // after wiping a corrupted keystore. Keeps token access from crashing the app.
            val prefs =
                try {
                    createEncryptedPrefs(context)
                } catch (_: Throwable) {
                    runCatching { context.deleteSharedPreferences(PREFS_NAME) }
                    runCatching { createEncryptedPrefs(context) }.getOrNull()
                }
            val cache = ConcurrentHashMap<String, String>()
            if (prefs != null) {
                runCatching {
                    for ((k, v) in prefs.all) {
                        if (v is String) cache[k] = v
                    }
                }
            }
            return LoadedState(prefs, cache)
        }

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
            val masterKey =
                MasterKey
                    .Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
            return EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }
}

actual class SecureStorageFactory {
    actual fun create(): SecureStorage = AndroidSecureStorage()
}
