package me.onvo.data.config

/**
 * Desktop base-URL provider.
 *
 * **onvo-new-api migration (DEV default):** with no override, the DESKTOP target now defaults to
 * the local onvo-new-api at `http://127.0.0.1:1010/` so the desktop app + live tests hit the local
 * `/v3` stack out of the box. Android/iOS still default to production-or-override (their actuals
 * are unchanged) — override them at build time with `-Ponvo.apiBaseUrl=...` / `ONVO_API_BASE_URL`
 * (e.g. `http://10.0.2.2:1010/` for the Android emulator).
 *
 * An explicit override always wins: pass a JVM system property (`-Donvo.apiBaseUrl=...`) or an
 * environment variable (`ONVO_API_BASE_URL`), e.g. to point desktop back at production.
 */
actual fun platformBaseUrlProvider(): BaseUrlProvider {
    val apiOverride = sysOrEnv("onvo.apiBaseUrl", "ONVO_API_BASE_URL")
    // No override → local onvo-new-api dev default (NOT production) for the desktop target.
    val effectiveApi = apiOverride?.takeIf { it.isNotBlank() } ?: LOCAL_DEV_API_BASE_URL
    return StaticBaseUrlProvider(
        resolveBackendConfig(
            apiOverride = effectiveApi,
            uploadOverride = sysOrEnv("onvo.uploadBaseUrl", "ONVO_UPLOAD_BASE_URL"),
            cdnOverride = sysOrEnv("onvo.cdnBaseUrl", "ONVO_CDN_BASE_URL"),
            webOverride = sysOrEnv("onvo.webBaseUrl", "ONVO_WEB_BASE_URL"),
        ),
    )
}

/** Local onvo-new-api dev host (seeded; login `you` / `password123`). Desktop default. */
private const val LOCAL_DEV_API_BASE_URL = "http://127.0.0.1:1010/"

private fun sysOrEnv(
    prop: String,
    env: String,
): String? = System.getProperty(prop)?.takeIf { it.isNotBlank() } ?: System.getenv(env)
