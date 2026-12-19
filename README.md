# ONVO Mobile

Cross-platform Kotlin Multiplatform + Compose Multiplatform mobile client for **ONVO**, targeting **iOS** (`iosArm64`, `iosSimulatorArm64`), **Android** (API 24+), and **Desktop** (JVM).

The app shares all networking, domain logic, state management, and UI against the **ONVO v3 REST API** (`api.onvo.me/v3/`), while preserving the native look, feel, and UX of the shipping SwiftUI iOS client using [**Nativra 1.0.0**](https://github.com/Nativra/Nativra) (iOS Liquid Glass & UIKit bars, sheets, dialogs, switches, pickers, share, and WebView; Material 3 on Android).

## Features

- **5-tab shell**: Timeline, Discover, Inbox (Questions / Archive / Sent + Direct Messages), Notifications, and Profile
- **Social & Stories**: Threaded posts and replies, quotes, bookmarks, likes/reposts, 24h Stories ring & viewer, Share Cards (Instagram Stories / Snapchat / Photos / system share)
- **Auth & Sessions**: Email/username + password, Sign in with Apple (SHA-256 nonce), OAuth via `ASWebAuthenticationSession` / Custom Tabs, guest/anonymous tokens, Keychain migration from the legacy SwiftUI app (`me.onvo.app.tokens`)
- **Settings & Plus**: Profile editing, privacy/safety/blocking, quiet hours & auto-archive schedules, device sessions, StoreKit 2 subscriptions on iOS (`me.onvo.ONVO.Monthly` / `.Annual`)
- **Bilingual EN / AR**: Full English and Arabic localization with live RTL layout switching and first-strong BiDi handling for user-generated text

## Toolchain

| Component | Version |
|---|---|
| Kotlin | `2.4.21` (DarwinKit `kotlin-linux-apple` compatible) |
| Compose Multiplatform | `1.12.2` |
| Nativra | `1.0.0` (`io.github.nativra:nativra-*`) |
| Android Gradle Plugin | `9.4.0` (`compileSdk 37`, `targetSdk 36`, `minSdk 24`) |
| Gradle Wrapper | `9.7.1` |
| JDK / JVM Target | JDK 21 (build & Desktop `jpackage`) / JVM 17 bytecode |
| iOS Deployment Target | iOS `17.0` (`me.onvo.ONVO`, arm64 + simulatorArm64) |

All dependency versions are centralized in [`gradle/libs.versions.toml`](gradle/libs.versions.toml).

## Module Structure

Seven Gradle modules wired by five convention plugins in `build-logic/`:

- **`:core`** — `AppResult`/`AppError`, `DispatcherProvider`, `AppLogger`, `CrashReporter`, `FeatureFlag`, `UiText`, localized `RelativeTime`
- **`:domain`** — Pure Kotlin models, repository interfaces, auth use cases, `PostInteractionStore`, `DeepLinkParser` / `PendingDeepLinks`, `AppEvents`, `ThreadAdapter`, `PostShareFormatter`, `UploadPurpose`
- **`:data`** — ONVO v3 Ktor client (`api.onvo.me/v3/`), JWT access/refresh + guest token auth, DTOs & mappers, `ResponseCache` (disk, 6 MiB, 14-day TTL), `ThreadCache` (80-entry FIFO), presigned CDN media uploader with 202 polling
- **`:platform`** — `expect`/`actual` native bridges for Android, iOS, and Desktop (Keychain / EncryptedSharedPreferences, Nativra share/pickers/webview/permissions, Sign in with Apple, OAuth, StoreKit 2 billing interface, AVPlayer / Media3, push/APNs, deep links, ATT, haptics, image resizing)
- **`:presentation`** — Hand-written MVI `ViewModel`s (State / Intent / Effect) depending only on `:domain` and `:core`
- **`:ui`** — Design system (`OnvoColor`, `OnvoFont`, `OnvoRadius`, `OnvoSpacing`, `GlassKit`), EN/AR i18n engine (`tr()` + `ui/src/commonMain/composeResources`), Navigation 3 shell (`@Serializable OnvoRoute`), and feature screens using Nativra 1.0.0
- **`:composeApp`** — Application entry points (Android, Desktop, iOS static `ComposeApp` framework) and Koin DI assembly (`appModules()`)
- **`iosApp/`** — Thin Swift host (`iOSApp.swift`, `AppDelegate.swift`, `StoreKitBridge.swift`, `Info.plist`, entitlements) linking the `ComposeApp` framework

## Running Locally

### Android

The client appends `/v3/` to the configured host. Without an override, it connects to production (`https://api.onvo.me/`). To target a local backend (e.g. port `1020`):

```bash
adb reverse tcp:1020 tcp:1020
./gradlew :composeApp:assembleDebug -Ponvo.apiBaseUrl=http://127.0.0.1:1020/
adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk
adb shell am start -n me.onvo.onvo.kmp.dev/me.onvo.composeApp.MainActivity
```

- Debug Android package: `me.onvo.onvo.kmp.dev`
- Optional overrides: `-Ponvo.apiBaseUrl=...`, `-Ponvo.uploadBaseUrl=...`, `-Ponvo.cdnBaseUrl=...`

### Desktop (JVM)

```bash
./gradlew :composeApp:run
```

### iOS

- **macOS / Xcode**: Open `iosApp/iosApp.xcodeproj` (the build phase runs `./gradlew :composeApp:embedAndSignAppleFrameworkForXcode`).
- **Linux CI**: Built headlessly on `ubuntu-24.04` via [DarwinKit](https://github.com/ios-linux/darwinkit) (`kotlin-linux-apple` + `xtool` + `x86sim`) and tested with `ui-test-actions`.

## Testing & Verification

```bash
./gradlew ktlintCheck                                      # Gating code style check
./gradlew detekt                                           # Static analysis (config/detekt/detekt.yml)
./gradlew :core:desktopTest :domain:desktopTest \
          :data:desktopTest :presentation:desktopTest \
          :ui:desktopTest :composeApp:desktopTest          # Unit, MockEngine & Koin DI graph tests
```

Live contract tests in `:data` are off by default and require `-Ponvo.liveTests=true` pointed at an isolated development server.

## Security & Public Repository Policy

This repository is **public**. Never commit:
- `google-services.json` or `GoogleService-Info.plist`
- Signing keystores, provisioning profiles, certificates, or API tokens
- Licensed Apple SDK / Xcode inputs or simulator runtimes

CI injects Firebase configs and Apple build inputs exclusively from GitHub Actions secrets and scrubs them after every run.

## Migration Documentation

See [`BASELINE.md`](BASELINE.md) and [`docs/migration/`](docs/migration/) for the iOS-to-KMP migration plan, architectural decisions log (`DECISIONS.md`), and progress notes. See [`CLAUDE.md`](CLAUDE.md) for contributor & agent engineering guidelines.
