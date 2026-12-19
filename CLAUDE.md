# ONVO Mobile — KMP / Compose Multiplatform Engineering Guide

## Overview

ONVO (`rootProject.name = "onvo"`) is a Kotlin Multiplatform + Compose Multiplatform client targeting **iOS** (`iosArm64`, `iosSimulatorArm64`), **Android** (API 24+), and **Desktop** (JVM). It replaces the standalone SwiftUI iOS client while keeping its exact visual design, layout, and UX through [**Nativra 1.0.0**](https://github.com/Nativra/Nativra) (`io.github.nativra:nativra-*` for iOS Liquid Glass / UIKit bars, sheets, dialogs, switches, pickers, share, and WebView; Material 3 on Android).

- **Backend**: ONVO **v3 REST API** (`https://api.onvo.me/v3/`), JWT Bearer access + refresh tokens, guest/anonymous tokens, cursor pagination, `{data}` / `{error}` JSON envelopes, and presigned CDN uploads (`POST /v3/uploads/permit` → multipart upload with `Bearer <upload_token>` → 200 immediate or 202 polling).
- **Storage**: No SQL database (Room/SQLite/KSP removed). Persistence uses platform Keychain / EncryptedSharedPreferences (`SecureStorage`), `multiplatform-settings` (`KvStore`), a 6 MiB / 14-day disk `ResponseCache` (scoped by token SHA-256), and an 80-entry FIFO `ThreadCache`.
- **Toolchain**: Kotlin `2.4.21` (matches DarwinKit `kotlin-linux-apple` Linux iOS cross-compilation), Compose Multiplatform `1.12.2`, Nativra `1.0.0`, AGP `9.4.0`, Gradle `9.7.1`, JVM target `17`, Android `compileSdk 37` / `targetSdk 36` / `minSdk 24`, iOS deployment target `17.0` (`me.onvo.ONVO`, version `3.2.0`).
- **RN-legacy removed**: Music player/YouTube provider, Drawing studio (`DrawingHtml.kt`), Movies/Coder WebViews, Airwave, IdQr 404 stub, `Md5PasswordHasher`, and `onvo-login.mp4` are deleted.

## Commands

All builds and tests run via the Gradle wrapper (CI runs on `ubuntu-24.04`).

### Build & Run
```bash
./gradlew :composeApp:assembleDebug                         # Android debug APK (me.onvo.onvo.kmp.dev)
./gradlew :composeApp:assembleRelease                       # Android release APK
./gradlew :composeApp:bundleRelease                         # Android AAB
./gradlew :composeApp:run                                   # Run Desktop app (me.onvo.composeApp.desktop.MainKt)
./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64   # iOS simulator framework
./gradlew :composeApp:linkReleaseFrameworkIosArm64          # iOS device framework
./gradlew clean
```

### Desktop Packaging (requires JDK 21 with `jpackage`, not Android Studio's JBR)
```bash
./gradlew :composeApp:packageDistributionForCurrentOS       # or packageDmg / packageMsi / packageDeb
```
Do **not** commit `org.gradle.java.home` in `gradle.properties`; set `JAVA_HOME` or `~/.gradle/gradle.properties`.

### Test & Lint
```bash
./gradlew ktlintCheck                   # GATING (ignoreFailures=false, ktlint 1.5.0 via ktlint-gradle 15.0.1)
./gradlew ktlintFormat                  # Auto-format
./gradlew detekt                        # Static analysis (config/detekt/detekt.yml, non-gating)
./gradlew :core:desktopTest :domain:desktopTest :data:desktopTest \
          :presentation:desktopTest :ui:desktopTest :composeApp:desktopTest
./gradlew allTests                      # Full KMP test suite
```
Live backend contract tests in `:data` are disabled by default; opt in with `-Ponvo.liveTests=true -Ponvo.apiBaseUrl=...` against an isolated dev server.

### Backend URL Overrides
```bash
./gradlew :composeApp:assembleDebug \
  -Ponvo.apiBaseUrl=http://127.0.0.1:1020/
# Optional: -Ponvo.uploadBaseUrl=... -Ponvo.cdnBaseUrl=... (flow into :data BuildConfig)
```
Blank values default to production (`https://api.onvo.me/`).

## Module Map

| Module | Convention Plugin | Targets | Purpose |
|---|---|---|---|
| `:core` | `onvo.kmp` | commonMain | `AppResult`/`AppError`, `DispatcherProvider`, `AppLogger`, `CrashReporter`, `FeatureFlag`, `UiText`, localized `RelativeTime` (EN/AR). |
| `:domain` | `onvo.kmp` | commonMain | Pure Kotlin models, repository interfaces, auth use cases, `PostInteractionStore`, `SessionScopedCache`, `DeepLinkParser` / `PendingDeepLinks`, `AppEvents`, `ThreadAdapter`, `PostShareFormatter`, `UploadPurpose` / `ImageDownscaler`. |
| `:data` | `onvo.kmp.android.library` | common / android / ios / desktop | Sole network layer: v3 Ktor `HttpClient`, proactive + single-flight JWT refresh, guest/anon token flow, repository impls, DTOs/mappers, `ResponseCache`, `ThreadCache`, `MediaUploader`, `KvStore`. |
| `:platform` | `onvo.kmp.compose.android.library` | common / android / ios / desktop | `expect`/`actual` native bridges + Nativra platform APIs (`nativra-share`, `nativra-file-picker`, `nativra-camera-picker`, `nativra-webview`, `nativra-permissions`), Keychain + `LegacyIosSessionMigrator`, Apple Sign-In, OAuth, StoreKit 2 billing contract, AVPlayer/Media3, push, deep links, ATT, haptics, `ImageResizer`. |
| `:presentation` | `onvo.kmp` | commonMain | Hand-written MVI `ViewModel`s (State / Intent / Effect). Koin-free; depends only on `:domain` and `:core`. |
| `:ui` | `onvo.kmp.compose.android.library` | common / android / ios / desktop | Design system (`OnvoColor`/`OnvoFont`/`OnvoRadius`/`OnvoSpacing`/`GlassKit`), EN/AR i18n (`tr()` + `ui/src/commonMain/composeResources`), Nativra UI (`nativra-ui`, `nativra-navigation`, `nativra-cupertino-icons`, `nativra-file-picker-coil`), Navigation 3 shell, feature screens & feature Koin modules. |
| `:composeApp` | `onvo.android.application` + `onvo.detekt` (+ KMP/Compose) | common / android / ios / desktop | Entry points (`MainActivity`, `MainKt`, `MainViewController` + static `ComposeApp` framework exporting `:domain`, `:presentation`, `:platform`), Koin `appModules()`, DI graph tests (`DiGraphTest`). |

`build-logic/convention/` publishes the five `onvo.*` convention plugins (`onvo.kmp`, `onvo.kmp.android.library`, `onvo.kmp.compose.android.library`, `onvo.android.application`, `onvo.detekt`).

## Architecture & Layering Rules

```
:core        (leaf)
  ├─ :domain       → :core
  ├─ :platform     → :core
  ├─ :data         → :core, :domain, :platform
  ├─ :presentation → :core, :domain
  ├─ :ui           → :core, :domain, :presentation, :platform   (NEVER :data)
  └─ :composeApp   → all six                                    (sole DI assembly root)
```

Hard rules:
- **`:ui` never depends on `:data`.** UI calls repositories only through `:domain` interfaces injected by Koin.
- **`:data` is the sole module aware of backend URLs, HTTP status codes, and DTO envelopes.** Map all errors into `AppError` and rethrow `CancellationException` before mapping.
- **`:domain` stays pure Kotlin** — no Ktor, Koin, Compose, or platform imports.
- **`:presentation` never imports `:data`, `:platform`, Koin, or raw `Dispatchers`.** Inject `DispatcherProvider`; place feature Koin `viewModel { ... }` modules in `:ui` (`me.onvo.ui.feature.<area>`) and include them in `:composeApp`'s `appModules()`.
- **`:platform` stays independent of `:domain`.** Expose inbound flows (e.g. `DeepLinkHandler.incomingUrls()`, `PushHandler.incomingNotifications()`) that `:composeApp` / `:ui` pipe into `DeepLinkParser` → `PendingDeepLinks`. Never throw across platform bridges; return sealed failure/unavailable results.
- **`:ui` never imports `:composeApp`'s `Res`.** Shared UI strings (`en.json`/`ar.json`) and design-system drawables live in `ui/src/commonMain/composeResources` (`me.onvo.ui.resources.Res`).

## Key Conventions

- **Version catalog**: All dependency and plugin versions live in `gradle/libs.versions.toml` (`libs.*`, `libs.plugins.*`). Use type-safe project accessors (`projects.core`, `projects.domain`, etc.).
- **Native controls (Nativra 1.0.0)**: Prefer Nativra controls (`AdaptiveTopBar`, `AdaptiveBottomSheet`, `AdaptiveAlertDialog`, `AdaptiveSwitch`, `AdaptiveDropDown`, `AdaptiveButton` + `LiquidGlassButtonColors`, `nativra-webview`, `nativra-file-picker`, `nativra-share`, `nativra-permissions`, `nativra-cupertino-icons`) so iOS renders native UIKit / Liquid Glass while Android uses Material 3.
- **Design tokens & Glass (`me.onvo.ui.theme`)**: Use `OnvoColor`, `OnvoFont`, `OnvoRadius`, `OnvoSpacing`, `Modifier.onvoGlass()`, `OnvoGlassButton`, and `OnvoBackdrop` (matching iOS `DesignSystem`). Legacy `OnvoTheme.colors/spacing/typography` are deprecated RN-era tokens.
- **Localization & BiDi (`me.onvo.ui.common`)**: Never hardcode English UI strings. Use `tr("key")` in composables and `trNow("key")` in non-composable callbacks/toasts. Wrap root navigation once in `OnvoLocaleProvider(locale)` so language toggles recompose without destroying back stacks or scroll state. Apply `TextStyle.autoDirection()` (`TextDirection.Content`) and `isRtlText()` for user-generated text.
- **Result types & collections**: Fallible suspend functions return `AppResult<T, AppError>` or `EmptyResult<AppError>`. Expose observable state as `Flow`/`StateFlow`. Use `ImmutableList` (`persistentListOf()`) in domain models and MVI states for Compose stability (configured in `compose_compiler_config.conf`).
- **`expect`/`actual`**: Provide working actuals for all three targets (`androidMain`, `iosMain`, `desktopMain`) using `.android.kt`, `.ios.kt`, and `.desktop.kt` suffixes. Only `iosArm64()` and `iosSimulatorArm64()` are configured (`iosX64` and `armv7` are dropped).
- **MVI pattern**: Hand-written `<Feature>Contract` (`State`, `Intent`, `Effect`), `MutableStateFlow` + `asStateFlow()`, `Channel(Channel.BUFFERED)` + `receiveAsFlow()`, single `onIntent(Intent)`, and `ObserveAsEvents` in `*Root` composables. Delegate like/bookmark/repost mutations to `PostInteractionStore`.
- **Navigation 3**: `@Serializable sealed interface OnvoRoute` with saved per-tab `TopLevelBackStack` (5 tabs: Timeline, Discover, Inbox, Notifications, Profile) and iOS interactive edge swipe-back (`PlatformSwipeBack`).
- **Code style**: 4-space indent, max line length `140` (`.editorconfig`), gating `ktlintCheck`, non-gating `detekt` (`config/detekt/detekt.yml`).

## Where Things Live

| Task | Files to touch |
|---|---|
| **Add a screen** | 1) `@Serializable` route in `ui/.../navigation/Routes.kt`; 2) `entry<NewRoute>` + `RenderRoute` branch in `ui/.../navigation/OnvoNavHost.kt`; 3) `*Root` in `ui/.../feature/<area>/`; 4) `<Feature>Contract` + `<Feature>ViewModel` in `presentation/.../feature/<area>/`; 5) `viewModel { }` in the feature's Koin module (`ui/.../feature/<area>/*Module.kt`), registered in `composeApp/.../di/AppModules.kt`. |
| **Add a v3 endpoint** | 1) Path constant in `data/.../config/BackendConfig.kt` (`EndpointPaths`); 2) method on `:domain` repository interface; 3) implementation + DTO/mapper in `data/.../repository/`; 4) Ktor `MockEngine` unit test in `data/src/commonTest/`. |
| **Add a platform bridge** | `expect` contract + factory in `platform/src/commonMain/`; actuals in `androidMain`, `iosMain`, `desktopMain`; bind in `platformModule` (`composeApp/.../di/AppModules.kt`). |
| **Add an i18n key** | Add EN + AR entries to `ui/src/commonMain/composeResources/files/en.json` and `ar.json`; read via `tr("area.screen.element")`. |
| **Update versions / plugins** | `gradle/libs.versions.toml` and `build-logic/convention/`. |
| **Update CI / Linux iOS build** | `.github/workflows/`, `scripts/ci/`, `e2e/`, `xtool.yml`. |

## Gotchas & Operational Notes

- **v3 Auth & Token Lifecycle**: Access tokens refresh proactively before `accessExpiry` and reactively on HTTP 401 via a single-flight mutex. Unauthenticated sessions mint and refresh guest/anonymous tokens (`vuse` / `anonVuse`). `NoOpPasswordHasher` is used because v3 accepts plaintext passwords over TLS (never client-side MD5).
- **Offline & Caches**: `ResponseCache` (6 MiB disk, 14-day TTL, keyed by SHA-256 of active token) falls back only on network errors for `auth/status`, `posts/inbox`, and `posts/sent`. `ThreadCache` (80-entry FIFO) and `SessionScopedCache` must clear on logout and relationship changes.
- **Media Upload Pipeline**: Pixel-accurate downscaling (`Avatar` 512 px, `Story` 1440 px, `Message` 1280 px — never UI points) via `ImageResizer` / `ImageDownscaler`. Multipart uploads to the CDN permit URL must override `Content-Type` and send `Bearer <upload_token>` only (never the user JWT), then poll HTTP `202` every `1.5 s` up to 20 times.
- **iOS Identity & Legacy Migration**: Bundle ID is exact-case `me.onvo.ONVO` (never `me.onvo.onvo`), iOS 17.0+, version `3.2.0`. `LegacyIosSessionMigrator` reads legacy Keychain service `me.onvo.app.tokens` (`AfterFirstUnlockThisDeviceOnly`) and UserDefaults `onvo_theme`/`onvo_lang` on first launch while preserving legacy items for rollback safety.
- **StoreKit 2 Billing**: Swift `StoreKitBridge` listens to `Transaction.updates` at launch, forwards the JWS to `POST /v3/subscriptions/apple`, and calls `transaction.finish()` **only** after backend verification succeeds.
- **AGP 9 Compatibility Flags**: `gradle.properties` sets `android.builtInKotlin=false` and `android.newDsl=false` so `com.android.library` + KMP continue working on AGP `9.4.0` (these flags remain softly enforced until AGP 10). `android-compileSdk = 37` is required by `nativra-ui:1.0.0`.
- **Desktop Lifecycle Owners**: `AppOwners` in `composeApp/.../App.kt` wires `LocalViewModelStoreOwner`, `LocalSavedStateRegistryOwner`, and `LocalLifecycleOwner` synchronously in `remember { ... .also { it.start() } }` before the first `koinViewModel()` composes.
- **CI & Secrets**: All GitHub Actions jobs run on `ubuntu-24.04` (no macOS runners). PR CI is gated by the `review-approved` label; heavy iOS (`darwinkit` + `x86sim` + `ui-test-actions`) and Android emulator E2E jobs run on `main`, `workflow_dispatch`, and PRs labelled `heavy-ci`. Firebase configs (`GOOGLE_SERVICES_JSON`, `GOOGLE_SERVICE_INFO_PLIST`) and Apple SDK inputs come strictly from Actions secrets and are never committed.
