# ONVO Mobile — Architecture & Ownership (ONVO 4.0)

`ONVO-me/onvo-mobile` is the unified **ONVO 4.0** Kotlin Multiplatform (KMP) + Compose Multiplatform (CMP) mobile client for Android, iOS, and Desktop, upgraded from ONVO v3.1.1 (`ab6b5e8`) to full ONVO 4.0 parity (`ONVO-me/onvo@4f94027a..7fa4c71d`) against the production v3 API (`https://api.onvo.me/v3`) while preserving all proven iOS production bridges and adding Android Google Play Billing.

---

## 1. ONVO 4.0 Gradle Module Graph (38 Modules + `iosApp/`)

The repository uses a **38-module** Gradle hierarchy organized into 4 layers plus the thin Swift iOS host (`iosApp/`):

- **Foundation & Runtime (10):** `:core`, `:domain`, `:data`, `:platform`, `:mvi`, `:design`, `:navigation`, `:play`, `:upload`, `:testkit`
- **Shared UI Kits (4):** `:shared:cards`, `:shared:people`, `:shared:posts`, `:shared:tools`
- **Features (22):** `:feature:auth`, `:feature:home`, `:feature:thread`, `:feature:compose`, `:feature:stories`, `:feature:games`, `:feature:rooms`, `:feature:player`, `:feature:inbox`, `:feature:chat`, `:feature:questions`, `:feature:people`, `:feature:profile`, `:feature:notifications`, `:feature:studio`, `:feature:projects`, `:feature:agents`, `:feature:settings`, `:feature:membership`, `:feature:share`, `:feature:search`, `:feature:extras`
- **App Host & Design Gallery (2 + Swift host):** `:composeApp` (Android `MainActivity`, iOS `MainViewController`, Desktop `Main`, Koin DI modules, 5-tab `AppShell` (`Home | Games | Build | Inbox | You`), static `ComposeApp` iOS framework exporting `:platform`), `:gallery` (design system preview app, non-shipping), and `iosApp/` (`iOSApp.swift`, `AppDelegate.swift`, `StoreKitBridge.swift`, `Info.plist`, `iosApp.entitlements`, `xtool.yml`, `CFBundleShortVersionString = 4.0.0`, `me.onvo.ONVO`, iOS `17.0` floor).

### Key Production Bridges Preserved & Added in ONVO 4.0
- **iOS Keychain & Legacy Migration:** `IosKeychainStorage` (`me.onvo.secure`, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`) + `LegacyIosSessionMigrator` (`me.onvo.app.tokens` → `me.onvo.secure`).
- **Native Sign in with Apple (Guideline 4.8):** `IosAppleSignInLauncher` (SHA-256 `nonce`, `ASAuthorizationAppleIDProvider`) wired directly into ONVO 4.0 `data.account.AuthRepositoryImpl` (`POST /v3/auth/apple`), rendered as a prominent full-width pill on iOS Welcome directly beneath `"Continue with email"` and above `[Google] [X]` (hidden on Android/Desktop).
- **Web OAuth & Universal Links:** `ASWebAuthenticationSession` (`prefersEphemeralWebBrowserSession = false`) + `applinks:onvo.me` + `onvo://profile/<handle>` deep link routing.
- **Dual-Platform Subscriptions:** StoreKit 2 (`StoreKitBridge.swift` + `POST /v3/subscriptions/apple` + Apple 3.1.1 **Restore Purchases** button) on iOS; Google Play Billing (`AndroidBillingManager.kt` + `POST /v3/subscriptions/google`, `onvo_plus` with `monthly`/`annual`) on Android.
- **Sandboxed Game Player:** iOS `WKWebView` + `WKContentRuleList` (`IosWebGameHost`) + Android `WebView` host (`:feature:player`), backed by `:play:{json,contract,session,sandbox}`.
- **Push, Theme & Privacy:** APNs/FCM guarded by `#if canImport(FirebaseCore)` with push token cleared on sign-out, ATT removed, `PlatformThemeAppearance` non-hijack fix preserved.

---

### Legacy v3.1.1 Module Graph (Historical Reference)

The repository uses a 7-module Gradle hierarchy plus the Swift iOS host (`iosApp/`).

```mermaid
flowchart LR
    core[":core\nAppResult, AppError,\nLogger, RelativeTime"]
    domain[":domain\nModels, Repos, AppEvents,\nDeepLinkParser, ThreadAdapter"]
    platform[":platform\nexpect/actual Bridges,\nNativra Wrappers, Billing"]
    data[":data\nKtor 3.5, Auth, Disk Cache,\nMedia Upload, Repositories"]
    presentation[":presentation\nMVI ViewModels,\nSeenBatcher, Paging"]
    ui[":ui\nOnvoTheme, I18n/Res, Nativra,\nFeatures, Share Cards, Nav"]
    composeApp[":composeApp\nKoin DI, App Entry Points\n(Android / iOS / Desktop)"]
    iosApp["iosApp/\nSwift Host, AppDelegate,\nStoreKitBridge, xtool.yml"]

    domain --> core
    platform --> core
    data --> core
    data --> domain
    data --> platform
    presentation --> core
    presentation --> domain
    ui --> core
    ui --> domain
    ui --> presentation
    ui --> platform
    composeApp --> ui
    composeApp --> data
    composeApp --> presentation
    composeApp --> domain
    composeApp --> platform
    composeApp --> core
    iosApp --> composeApp
    iosApp -.->|exported framework| platform
```

### Module Boundaries & Key Invariants

| Module | Layer Responsibility | Allowed Dependencies | Hard Constraints |
|---|---|---|---|
| `:core` | Pure KMP primitives (`AppResult`, `AppError`, `Logger`, `CrashReporter`, `RelativeTime`, collection helpers) | Kotlin stdlib, coroutines, `kotlinx-datetime` | Zero Android/UI/network/serialization dependencies |
| `:domain` | Pure business models, repository interfaces, `AppEvents`, `DeepLinkParser` / `PendingDeepLinks`, `ThreadAdapter`, `PostShareFormatter`, `PostInteractionStore`, `UploadPurpose` | `:core`, coroutines, `kotlinx-datetime`, `kotlinx-collections-immutable` | Pure KMP — no Ktor, no `kotlinx.serialization`, no Compose, no Koin |
| `:platform` | `expect`/`actual` platform bridges (Keychain/EncryptedPrefs, `LegacyIosSessionMigrator`, `AppleSignInLauncher`, `WebOAuthLauncher`, `PushHandler`/`PushTokenProvider`, `DeepLinkHandler`, `BillingManager`, `ShareSheet`, `GallerySaver`, `InAppBrowser`, `ImageResizer`, `Haptics`, `Clipboard`, `TrackingPermission`) + Nativra `@Composable` wrappers | `:core`, Compose (via `onvo.kmp.compose.android.library`), `nativra-{share,file-picker,camera-picker,webview,permissions}` (`api`) | Every `expect` MUST have working `actual` on `androidMain`, `iosMain`, and `desktopMain`; stays independent of `:domain` |
| `:data` | Ktor 3.5 HTTP client (`OkHttp`/`Darwin`/`CIO`/`Mock`), `@Serializable` v3 DTOs, `OnvoAuthPlugin` (single-flight refresh, proactive expiry, anon token mint), `ResponseCache` (6 MiB / 14d / SHA-256 scoped), `ThreadCache` (FIFO 80), `MediaUploader` (permit + 202 polling), repository implementations | `:core`, `:domain`, `:platform`, Ktor, `kotlinx-serialization`, `multiplatform-settings` | Origin-scoped Bearer tokens; never leak user JWT to CDN upload URLs |
| `:presentation` | MVI contracts & ViewModels (`HomeViewModel`, `ThreadDetailViewModel`, `ThreadListViewModel`, `ProfileViewModel`, `StoriesViewModel`, `InboxViewModel`, `DirectMessagesViewModel`, `NotificationsViewModel`, `SettingsViewModel`, `AuthViewModel`, etc.) | `:core`, `:domain`, coroutines, `kotlinx-collections-immutable`, JetBrains Lifecycle | No Compose UI imports, no Koin (`viewModel{}` modules live in `:ui` or `:composeApp`) |
| `:ui` | Design system (`OnvoColor`, `OnvoRadius`, `OnvoSpacing`, `OnvoFont`, `Modifier.onvoGlass`, `OnvoStrings` / `tr()`), `ui/src/commonMain/composeResources` (`Res = me.onvo.ui.resources`), shared components, all feature screens, Share Card Studio, Nav3 / `OnvoNavHost` | `:core`, `:domain`, `:presentation`, `:platform`, CMP, Nativra (`nativra-ui`, `nativra-navigation`, `nativra-cupertino-icons`, `nativra-file-picker-coil`), Coil 3, `qrose`, Koin | Zero hardcoded English UI strings (use `tr()` keys); BiDi `autoDirection()` on all user text; every `expect` needs Android/iOS/Desktop `actual` |
| `:composeApp` | Application hosts (`MainActivity`, `MainViewController`, Desktop `main`), Koin DI wiring (`AppModules.kt` + feature modules), `LaunchView` & `OnvoLocaleProvider`, static `ComposeApp` iOS framework exporting `:platform` | All 7 modules, Koin | Only `iosArm64()` and `iosSimulatorArm64()` targets (`iosX64` / `armv7` dropped) |
| `iosApp/` | Thin Swift host (`iOSApp.swift`, `AppDelegate.swift`, `StoreKitBridge.swift`), `Info.plist`, `iosApp.entitlements`, `Assets.xcassets`, `xtool.yml` (Linux build manifest) | Static `ComposeApp.framework`, StoreKit 2, Apple system frameworks; Firebase guarded by `#if canImport(FirebaseCore)` | Bundle ID `me.onvo.ONVO` (exact case), deployment target iOS `17.0`, version `3.2.0`; **never** commit `GoogleService-Info.plist` |

---

## 2. Target Toolchain Stack

Aligned with PR #2 (`module/foundation-toolchain`) and Linux iOS cross-compilation via DarwinKit `v1.1.10`:

| Component | Baseline (`dc9c691`) | Target (`PR #2`) | Notes |
|---|---|---|---|
| Kotlin | `2.3.21` | **`2.4.21`** | Required by DarwinKit `v1.1.10` (`kotlin-2.4.21.patch`) for Linux iOS builds |
| Compose Multiplatform | `1.11.0` | **`1.12.2`** | Compatible with Kotlin 2.4.21 and Nativra 1.0.0 |
| Lifecycle / Nav3 | `2.10.0` / `1.1.1` | **`2.11.0`** / **`1.2.0`** | Ships Kotlin 2.4 `commonMain` + `iosArm64`/`iosSimulatorArm64` metadata/klibs |
| AGP / Gradle | `9.1.1` / `9.4.1` | **`9.4.0`** / **`9.7.1`** | Matches Nativra 1.0.0 build matrix; CI runs JDK 21, bytecode target JVM 17 |
| Android SDK | `min 24` / `compile 36` / `target 36` | `min 24` / **`compile 37`** / `target 36` | `nativra-ui-android:1.0.0` declares `minCompileSdk=37` |
| Native Controls | Compose-only | **Nativra `1.0.0`** (`io.github.nativra:nativra-*`) | 11 Maven Central artifacts (`core`, `io`, `ui`, `navigation`, `cupertino-icons`, `share`, `file-picker`, `file-picker-coil`, `camera-picker`, `webview`, `permissions`) |
| Networking / JSON | Ktor `3.5.0` / Serialization `1.9.0` | Ktor `3.5.0` / Serialization **`1.13.0`** | Coroutines `1.11.0`, Immutable `0.5.2`, Coil `3.6.2` |
| Static Analysis | `ktlint` only | `ktlint-gradle 15.0.1` + `detekt 1.23.8` | `config/detekt/detekt.yml` aligned with `.editorconfig` (140-char lines) |
| iOS Targets | `iosArm64`, `iosSimulatorArm64` | `iosArm64`, `iosSimulatorArm64` | `x86sim` executes `iosSimulatorArm64` on Linux; `iosX64` not required |

---

## 3. Code Ownership Matrix

Each workstream owns disjoint file paths to prevent merge conflicts. Cross-boundary changes are requested via explicit contracts on the swarm board rather than direct edits outside an owner's paths.

| Owner | Owned Paths | Primary Responsibilities |
|---|---|---|
| **foundation** | `gradle/libs.versions.toml`, `gradle/wrapper/**`, `settings.gradle.kts`, `build-logic/**`, root `build.gradle.kts`, `gradle.properties`, `compose_compiler_config.conf`, `README.md`, `CLAUDE.md`, `BASELINE.md`, legacy `docs/*` (NOT `docs/migration/**`), `config/detekt/**`, RN-legacy packages (`ui/feature/{music,drawing,extras,misc,generic}`, `presentation/feature/{generic,misc}`, `data/music`) | Toolchain & Nativra 1.0.0 upgrade, unused dependency pruning, deletion of retired RN-legacy features, root docs update |
| **ci** | `.github/**`, `scripts/ci/**`, `e2e/**`, `xtool.yml`, `docs/ci-secrets.md` | Review-gated light CI (`ci.yml`), Linux iOS build + `x86sim` E2E (`ios-linux`), Android KVM emulator E2E (`android-e2e`), all on `ubuntu-24.04` |
| **core-data** | `:core` (`core/**`), `:domain` (`domain/**`), `:data` (`data/**`, excl. `data/music`) | v3 API parity (114 ops), auth refresh & anon tokens, disk `ResponseCache` + `ThreadCache`, `DeepLinkParser`, `AppEvents`, `ThreadAdapter`, `PostShareFormatter`, localized `RelativeTime`, pixel-correct `MediaUploader` + 202 polling, `ThreadNavigationTests` |
| **platform-ios** | `:platform` (`platform/**`), `iosApp/**` (excl. `xtool.yml`) | `iosApp` identity (`me.onvo.ONVO`, iOS 17.0), `Info.plist`, entitlements, all `iosMain`/`androidMain`/`desktopMain` bridges, Nativra wrappers, Sign in with Apple (SHA-256 nonce), `ASWebAuthenticationSession` OAuth, `LegacyIosSessionMigrator`, Swift `AppDelegate` push, StoreKit 2 `StoreKitBridge` |
| **design-system** | `ui/src/*/kotlin/me/onvo/ui/{theme,common,image}/**`, `ui/src/commonMain/composeResources/**`, `composeApp/src/commonMain/composeResources/**` | i18n engine (`tr()`, `trNow()`, `OnvoLocaleProvider`, EN/AR JSON + BiDi `autoDirection()`), iOS semantic color/spacing/radius/font tokens, `Modifier.onvoGlass` + Nativra Liquid Glass buttons, shared components (`Avatar`, `EmptyArt`, `ToastHost`, `ImageCropper`, `MediaEmbed`, `SocialBrand`, `OnvoBackdrop`, etc.), brand fonts & assets |
| **shell** | `ui/src/*/kotlin/me/onvo/ui/navigation/**`, `ui/feature/auth/**`, `presentation/feature/auth/**`, `composeApp/**` (excl. `composeResources`) | `LaunchView`, 5-tab Nativra shell (`timeline`, `discover`, `inbox`, `notifications`, `profile`), `@Serializable OnvoRoute`, cold-start deep link consumption, `AuthRoot` + `ForgotPasswordRoot`, `VerifyEmailBanner`, `AppearanceSheet`, `WebAdModal` & server prompt host, Koin DI assembly |
| **feature-feed** | `ui/feature/{home,search,compose,social}/**`, `presentation/feature/{home,search,compose,social}/**` | Timeline (`HomeViewModel`, explore fallback, `SeenBatcher`, retryable paging), `ThreadCard`, `ThreadDetailRoot` (depth-2 replies, pending retry, unified action menu), consolidated composers (`ComposeSheet`, `AnswerComposer`, `QuoteComposer`, `EditMessageSheet`, `AskComposer`, `CatalogSheet`), `DiscoverRoot`, `CategoryFeedRoot`, `BookmarksRoot`, `ReportSheet`, `PeopleListSheet` |
| **feature-profile-stories** | `ui/feature/{profile,stories,qr,media}/**`, `presentation/feature/{profile,media,stories}/**` | `StoriesRow` (persistent `+`), `StoryViewerScreen` (3-page window, gesture arbitration, 5 s monotonic timer, captions, story share URL), `StorySheets`, `StoryDeepLinkRoot`, `ProfileRoot` (neutral header, 16 links, Plus badge, PR #7 pagination fix), `FollowList`, `AvatarViewer`, `OnvoLinkRoot` (cached QR + localized self-test) |
| **feature-messaging** | `ui/feature/{messages,notifications,dms}/**`, `presentation/feature/{messages,notifications,dms}/**` | `InboxRoot` (3 tabs, focus mode, harm blur, `InboxSeenTracker` flush-on-dispose, `InboxReceivedState`), `SenderInfoSheet`, `DirectMessagesRoot` & `DirectThreadRoot` (`dms/unread/count`, 5,000-char cap), `NotificationsRoot` (all 9 types incl. `bookmark`, day sections, 3-avatar grouping, follow requests) |
| **feature-settings** | `ui/feature/{settings,premium}/**`, `presentation/feature/{settings,premium}/**` | `SettingsRoot` (10 rows + Sign Out), `EditProfile` (16 `LinkType`s w/ title, avatar upload), `EditField` (300 ms username check), `Account` (gender save fix, password, delete/deactivate), `Safety` (no spurious initial POST, blocked words/accounts), local-TZ schedules, `Sessions`, `OGLinkCardEditor`, `PremiumRoot` (StoreKit 2 + Restore + Stripe portal) |
| **share-cards** | `ui/feature/share/**`, `presentation/feature/share/**` | `ShareSheet` (Link + Card modes, RFC 3986 encoding fix, off-main-thread cached previews), 12+1 `ShareCardTemplate`s (`Noir`..`Ocean` + `CountryShareCard`), `ProfileLinkCard`, `360×640 dp @ 3×` (`1080×1920` PNG) renderer, Instagram Stories / Snapchat / Photos delivery |
| **reconciler** | `docs/migration/**` | Cross-branch content reconciliation (`ONVO-me/onvo` + `ONVO-me/onvo-kmp`), `ARCHITECTURE.md`, `DECISIONS.md`, `PARITY.md`, `SECRETS.md` |
| **reviewer** | Read-only (reviews all PRs) | Mandatory pre-CI code inspection (`review-approved` / `changes-requested` labels) |
| **integrator** | `main` branch (merges only) | Dependency-ordered squash merges, conflict resolution, `main` CI monitoring, heavy iOS/Android E2E triggers |

---

## 4. CI/CD & Quality Gate Flow

All builds and tests run exclusively on **GitHub Actions `ubuntu-24.04`** (zero local builds, zero macOS runners). Light CI enforces strict gating on Gradle wrapper validation, Android debug APK assembly, Desktop compile + JVM tests, and **Linux iOS klib cross-compilation across all 7 modules** (`iosArm64` + `iosSimulatorArm64`, re-enabled as strictly gating in PR #42):

```mermaid
flowchart TD
    pr["Author opens PR\n(module/<owner>-<topic>)"] --> rev["@reviewer inspects full diff\n(compile, expect/actual, parity, ktlint, secrets)"]
    rev -->|issues found| chg["Label: changes-requested\nAuthor fixes & re-requests delta review"]
    chg --> rev
    rev -->|approved| app["Label: review-approved"]
    app --> light["Light CI (ci.yml)\nwrapper · Android debug APK · desktopTest ·\nstrict ios-klib (7 modules) · ktlint (advisory)"]
    light -->|green| merge["@integrator squash-merges to main\nin dependency order"]
    merge --> heavy["Heavy CI on main (or heavy-ci label)\nios-linux (DarwinKit + x86sim + ui-test-actions)\nandroid-e2e (API 35 KVM + two-phase DemoMode)"]
```

### Final ONVO 4.0 Verification Runs (PR #47, `feat/onvo-4.0-migration@230373a`)

| Workflow | Run | Outcome | Notes |
|---|---|---|---|
| **Light CI** (`ci.yml`) | [`51969281755`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51969281755) | **PASS** | Wrapper, Android `assembleDebug`, Desktop compile + JVM tests (incl. `DiGraphTest` & `AuthRepositoryTest`), and strict `ios-klib` across all 38 modules (`iosArm64` + `iosSimulatorArm64`) green |
| **iOS Live E2E (`x86sim`)** (`ios-linux.yml`) | [`51970824736`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51970824736) | **PASS (8/8, 0 crashes)** | Static `ComposeApp` → `ONVO.app` (`4.0.0`, `minos 17.0.0`), **40 live screenshots**, `rtl_verified: true`, Apple+Google+X Welcome, Games Store/Rooms/Library, Build Studio, Inbox/DM, Notifications, Profile, Settings, Membership, Light Mode, Dark Arabic RTL, `onvo://profile/` deep link |
| **Android Live E2E (API 35 KVM)** (`android-e2e.yml`) | [`51969279209`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51969279209) | **PASS (8/8, 0 crashes)** | `-gpu swangle_indirect -feature -Vulkan`, **29 live screenshots**, all 5 tabs + Games/Build/Inbox/DMs/Notifications/Profile/Settings/Membership/Deep Link/Sign-Out + `run_teardown=true` |

### Historical v3.1.1 Verification Runs on `main@4382207` (PRs #1–#45 Merged)

| Workflow | Run | Outcome | Notes |
|---|---|---|---|
| **Light CI** (`ci.yml`) | [`50544240172`](https://github.com/ONVO-me/onvo-mobile/actions/runs/50544240172) | **PASS** | Wrapper, Android `assembleDebug`, Desktop compile + JVM tests, and strict `ios-klib` across all 7 modules (`iosArm64` + `iosSimulatorArm64`) green |
| **Android API 35 KVM E2E** (`android-e2e.yml`) | [`50544240175`](https://github.com/ONVO-me/onvo-mobile/actions/runs/50544240175) | **PASS (5/5, 0 skips)** | Two-phase Auth → DemoMode 5-tab navigation, `open-thread`, and `arabic-rtl` (`rtl_verified: true`, 8/8 screenshots uploaded) |
| **iOS on Linux** (`ios-linux.yml`) | [`50544240206`](https://github.com/ONVO-me/onvo-mobile/actions/runs/50544240206) | **PASS (preflight)** | Secret preflight passed; heavy `x86sim` job skipped cleanly because licensed Apple SDK Actions secrets are not yet configured in the public repo |
