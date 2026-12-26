# ONVO Mobile — Architectural & Technical Decisions Ledger

This document compiles every non-obvious technical decision recorded across PR `"Decisions"` sections and swarm-wide architectural rulings during the iOS → KMP migration. (final snapshot: **all 45/45 migration PRs #1–#45 merged on `main@4382207`**, green across Light CI `50544240172`, Android API 35 E2E `50544240175` 5/5, and iOS-on-Linux preflight `50544240206`).

---

## 1. Cross-Cutting & Scope Decisions

### D-001: Unified Compose Multiplatform + Nativra 1.0.0 Architecture
- **Source:** Migration Plan §1.3 & Board #24
- **Decision:** Build one shared Kotlin/Compose Multiplatform app in `ONVO-me/onvo-mobile` across Android, iOS, and Desktop, using **Nativra 1.0.0** (`io.github.nativra:nativra-*`) for native UIKit/Liquid Glass controls, sheets, dialogs, bars, switches, pickers, share sheets, and WebViews while keeping 100% look, feel, and UX parity with the shipping SwiftUI iOS client (`apps/ios`).

### D-002: Design System Resources & i18n JSON Location (`:ui` instead of `:composeApp`)
- **Source:** `@design-system` Contract (Board #45, PR #5)
- **Decision:** Place shared i18n JSON dictionaries (`en.json`, `ar.json` — 1,110 keys with 100% EN/AR parity), canonical brand fonts (`IBM Plex Sans Arabic` + `Inter`), and design-system drawables in `ui/src/commonMain/composeResources` (`me.onvo.ui.resources.Res`) rather than `:composeApp`.
- **Rationale:** `:ui` cannot depend on `:composeApp`; hosting resources in `:ui` makes `Res` directly visible to all feature screens without inverting the module graph.

### D-003: Keep Restore Purchases Button on iOS Plus Paywall (Apple Guideline 3.1.1)
- **Source:** `@coordinator` Ruling (Board #93, PR #34)
- **Decision:** **Keep** the explicit **Restore Purchases** button on `PremiumRoot` on iOS, overriding `ONVO-me/onvo@mainsa`'s `docs/plus-subscribe-only.md`.
- **Rationale:** Apple App Review Guideline 3.1.1 strictly requires a user-accessible restore control for auto-renewable subscriptions.

### D-004: Branch Reconciliation Scope (`origin/mainsa` vs `origin/main@4f94027a`)
- **Source:** Reconciler Report `06-branch-reconciliation.md` & `@coordinator` Ruling (Board #93)
- **Decision:**
  - **Exclude** Reflx AI / LLMProxy (removed in `3655066`), tracked PR #9 secrets (`apps/api/.env.example`, `apps/api/assets/firebase.json`), retired seasonal Saudi National Day event, old RevenueCat stubs from `ONVO-me/onvo-kmp@testing`, and Drawing Studio / `TrendingDrawings` (retiring RN-legacy drawing bloat; `/feed/drawings/trending` is absent from `main`'s API).
  - **Preserve** all `main@4f94027a` Dec 18 work (private follow requests, Oblien Stripe checkout + webhook signing, `uploads/status/:id` polling, Catalog picker, `OAuthAttempt` nonce validation, `ThreadNavigationTests`).
  - **Port** high-value `mainsa` bug fixes & permanent features (PR #7 profile pagination fix, neutral profile header, `InboxSeenTracker`/`InboxReceivedState`, Notifications day sections, canonical fonts, 370 non-AI i18n keys, `ServerPromptHost`, `PushRecipientGate`, and `ProfileTheme`/`ProfileCharm`/Country card with graceful 404 fallback).

### D-005: Zero-Secret Public Repository & Review-Before-CI Gate
- **Source:** Board #24 (RULES #4, #5), PR #1, PR #19, PR #23
- **Decision:** `ONVO-me/onvo-mobile` is public. No Firebase configs, keystores, tokens, or licensed Apple SDK/Xcode/simulator inputs may ever be committed, cached, logged, or uploaded as artifacts. Every PR requires `@reviewer` approval (`review-approved`) before CI runs.

### D-006: Debug-Only Two-Phase DemoMode Harness for Credential-Free CI E2E
- **Source:** Board #152/#181/#193, PR #25, PR #35, PR #37
- **Decision:** Run E2E in two phases: Phase 1 verifies the real unauthenticated Auth screen on normal cold launch; Phase 2 relaunches with a debug-only DemoMode signal (`--ez onvo_demo true` on Android, `--env ONVO_DEMO=1` + `-- --demo` on iOS `x86sim`), backed by `DemoModeEngine` (Ktor `MockEngine`) + in-memory `DemoSecureStorage` (`@maya`) so CI walks all 5 tabs, ThreadDetail, and Arabic RTL with zero real credentials.

### D-007: Live Dual-Runner Visual Parity Fixes (Waves 1–3, `b20f1f1`)
- **Approved Full-Screen Presentation for `Account` & `Blocked words`:** Per explicit user sign-off, `SettingsAccount` (`34-settings-account`) and `SettingsBlockedWords` (`36-settings-blocked-words`) remain full-screen pushed routes instead of modal sheets while matching `Swift Ref`'s inner sentence-case headers, primary-label `Gender` picker with `chevron.up.chevron.down`, full-capsule `Add a word...` input, and `22.dp` grouped card styling.
- **Floating Edge-to-Edge `UITabBar` Overlay (`IosTabBar.ios.kt`):** Content scrolls edge-to-edge behind the native UIKit Liquid Glass pill (`LocalTabBarOverlayBottomPadding = 96.dp`), with filled SF Symbols on unselected tabs (`house.fill`, `safari.fill`, `tray.fill`, `bell.fill`, `person.crop.circle.fill`) and resilient retry loading for the circular profile avatar.
- **Prevent iOS `UIWindow` Theme Hijack (`PlatformThemeAppearance.ios.kt`):** `OnvoTheme` passes `dark: Boolean?` (`null` for `ThemePreference.System` → `UIUserInterfaceStyleUnspecified`) with `isAppTheme = true`. Transient dark media overlays (`StoryViewerScreen`, `StoryDeepLinkRoot`, `AvatarViewer`, `MessageImage`) do not mutate `UIWindow.overrideUserInterfaceStyle`, preventing permanent Dark Mode hijack after closing a story and keeping `StoryCommentsSheet` matched to the app's active Light/Dark theme.
- **Exact SF Symbol Vectors & Custom `OnvoIosSwitch` (`OnvoSfVectors.kt`, `SettingsComponents.kt`):** Added geometric SF Symbol vectors (`Cpu`, `ChartLineUptrend`, `Film`, `Sportscourt`, `SafariCompass`, `SliderHorizontal3`, `KeyVertical`) and a borderless iOS-exact `51×31 dp` `OnvoIosSwitch` to eliminate Skiko Material3 dark OFF-switch outlines on iOS.
- **Smooth Radial Glows & BiDi Isolation (`LaunchView.kt`, `PremiumRoot.kt`, `StoriesRow.kt`, `ThreadCard`):** Replaced Skiko square `.blur(...)` artifacts with `drawBehind` radial gradients and enforced `TextDirection.ContentOrLtr` / `.autoDirection()` on Latin display names, `@handles`, and story usernames so Arabic RTL truncation ellipses always render at the trailing end.

---

## 2. Decisions Compiled from Merged PRs (#1–#45)

### PR #1 — `module/ci-light-gate` (`ci`, **MERGED**)
- **Review-gated concurrency split:** Real runs share `ci-<pr>-run` (`cancel-in-progress: true`); no-op / unrelated-label runs use `ci-<pr>-noop-<run_id>` (with `unlabeled` synced for `changes-requested` removal).
- **JDK 21 everywhere in CI** while Kotlin/Android bytecode targets remain JVM 17.
- **Gradle cache read-only on PRs** (write only on `refs/heads/main`).
- **iOS klib cross-compilation on Linux** via `-Pkotlin.native.enableKlibsCrossCompilation=true` without Apple SDK inputs.

### PR #2 — `module/foundation-toolchain` (`foundation`, **MERGED**)
- **Kotlin `2.4.21` + CMP `1.12.2` + AGP `9.4.0` + Gradle `9.7.1`:** Matches DarwinKit `v1.1.10` (`kotlin-2.4.21.patch`) and Nativra 1.0.0.
- **`lifecycle 2.11.0` + `navigation3 1.2.0` (`1837668`):** Bumped from `2.10.0`/`1.1.1` because `2.10.0` only shipped legacy `uikitArm64`/`uikitSimArm64` metadata, whereas `2.11.0`/`1.2.0` ship Kotlin 2.4 `commonMain` + `iosArm64`/`iosSimulatorArm64` metadata/klibs.
- **`android-compileSdk = 37`** (required by `nativra-ui-android:1.0.0` `minCompileSdk=37`; `targetSdk` stays 36).
- **`:platform` switched to `onvo.kmp.compose.android.library`** so Nativra's `@Composable` share/picker/WebView wrappers compile and export via `api(...)`.
- **`detekt 1.23.8` + `ktlint-gradle 15.0.1` (`ktlint 1.5.0` CLI):** Gradle 9 + Kotlin 2.4 support while keeping 1.x rules stable.

### PR #3 — `module/feature-feed-presentation` (`feature-feed`, **MERGED**)
- **Source-compatible `HomeViewModel` constructor** (optional trailing `exploreFetcher` & `seenFlusher` hooks) until DI wires `FeedRepository`.
- **Pagination error guard:** Blocks auto-scroll `LoadMore` while `loadMoreError != null`; explicit `RetryLoadMore` resumes from the exact cursor.
- **Separation of `SeenBatcher` (8-card `feed/seen`) vs `QualifiedPostViews` (`feed/views`).**

### PR #4 — `module/shell-routes-and-backstack` (`shell`, **MERGED**)
- **Nav3 (`androidx.navigation3`) over `nativra-navigation` for route stacks:** Retains per-entry `ViewModelStore` + `SaveableStateHolder` + process-death persistence (`rememberSavedTopLevelBackStack`), paired with `Modifier.platformEdgeSwipeBack` on iOS and Nativra `AdaptiveNavigationBar` for native UIKit tabs.
- **Custom `ReportTargetSerializer`** via stable `wire` string so `:domain` stays serialization-free.
- **Compact `@SerialName` keys + corrupt-payload fallback** on saved back-stack restoration.

### PR #5 — `module/design-system-contract` (`design-system`, **MERGED**)
- **Resources hosted in `ui/src/commonMain/composeResources` (`me.onvo.ui.resources.Res`)** (see D-002; 1,110 EN/AR keys).
- **Deprecated legacy `OnvoTheme` shims kept** so unmigrated screens compile during phased rollout.
- **Nativra Liquid Glass & `AdaptiveAlertDialog` split into PR #36** so PR #5 could land independently of PR #2.

### PR #6 — `module/core-data-media-upload` (`core-data`, **MERGED**)
- **202 poll exhaustion maps to `AppError.Network.Timeout`** instead of `Serialization`.
- **`MediaRepository` defaults throw `UnsupportedOperationException`** (replacing stale `501` TODOs while keeping partial test fakes compiling).
- **Post-downscale MIME sniffing + lossless PNG bypass** (`uploadPng` preserves transparency for drawings); `MAX_UPLOAD_BYTES = 6 MiB` aligned with `uploads.routes.ts`.
- **Explicit `TextContent` JSON body** for `POST uploads/permit` (independent of `ContentNegotiation`).

### PR #7 — `module/feature-settings-presentation-logic` (`feature-settings`, **MERGED**)
- **Local ↔ UTC schedule conversion (`ScheduleTimeCodec`):** Converts local wall times to UTC `HH:mm` at API boundary and back on display (fixes Bug #14).
- **Wide-gamut Display P3 color clamping (`OgColorHex`):** Sanitizes `NaN` and clamps RGB floats into `[0f, 1f]` before `#RRGGBB` quantization (fixes Bug #26).
- **Legacy 1-arg `SettingsViewModel` left untouched** in PR #7 for standalone CI compilation.

### PR #8 — `module/core-data-domain-logic` (`core-data`, **MERGED**)
- **Adopted `DeepLink` / `DeepLinkTarget` / `PendingDeepLinks` naming** with covariant `parsePush(data: Map<String, String?>)`.
- **Nullable `ThreadNode<T>.isRoot: Boolean?`** preserving iOS `Thread.swift`'s tri-state root heuristic.
- **Pure common Kotlin grapheme scanner in `PostShareFormatter`** (surrogate pairs, Arabic harakat, ZWJ emoji, regional indicators, CRLF).
- **Separated `RelativeTime.full()` (Arabic plural categories 0/1/2/3–10/11–99/100+) from `RelativeTime.timestamp()`.**
- **Non-suspending `DefaultAppEvents`** (`MutableSharedFlow(replay = 0, extraBufferCapacity = 64, DROP_OLDEST)`).

### PR #9 — `module/shell-ios-framework-exports` (`shell`, **MERGED**)
- **Promoted `projects.domain`, `projects.platform`, `projects.presentation` to `api` in `composeApp/build.gradle.kts`** so `framework { export(...) }` exposes `:platform` to Swift (`AppDelegate`, `StoreKitBridge`, `iOSApp`) alongside 11 linked Apple frameworks.

### PR #10 — `module/core-data-endpoints-contracts` (`core-data`, **MERGED**)
- **Dual catalog search (`search` + `searchCatalog`):** Keeps legacy `List<PostContent>` return while exposing typed `List<CatalogItem>`.
- **Source-compatible additive contracts** (defaulted methods and trailing properties).
- **Decoupled `StatusRepositoryImpl.markInboxAnswered()` from `unreadMessages`** (fixes Bug #9).
- **Anonymous `sendQuestion` omits `media_upload_id`** and sends `media_url` + `media_type` matching backend ownership checks.

### PR #11 — `module/feature-messaging-dms` (`feature-messaging`, **MERGED**)
- **`DirectMessagesUnreadStore` backed exclusively by `GET dms/unread/count`** (decoupled from `auth/status` inbox counts).
- **Chronological ascending display with top "Earlier messages" trigger** (refresh supersedes in-flight `loadEarlier` and preserves locally sent messages).
- **Soft 5,000-char enforcement on send** (counter at ≥4,500 chars, `dm.long` toast without truncating draft).

### PR #12 — `module/shell-auth-ui` (`shell` / `auth-ui`, **MERGED**)
- **Exact iOS `AuthRoot` + 3-step `ForgotPasswordRoot`** with `LegacyAuthCompat` wrappers preserving legacy navigation call sites until shell switches over, plus `ForgotPasswordIntent.Reset` on dispose.

### PR #13 — `module/feed-social-discover` (`feature-feed`, **MERGED**)
- **Split `CategoryFeedRoot` into PR #33** to avoid a circular merge dependency with `ThreadFeed` (PR #24).
- **Preserved `SearchViewModel` 4-arg constructor and `@Deprecated` `SearchRoot`/`SearchIcons` shims.**
- **Distinct error state in Discover search & retryable pagination in `PeopleListViewModel`.**
- **Dual-package `PeopleListTab`** (`presentation` definition + `ui` typealias).

### PR #14 — `module/share-cards-studio` (`share-cards`, **MERGED**)
- **Plus gating with async server enforcement hook (`ShareCardExportPolicy`):** Preserves preview-all/gate-on-export UX while enabling future backend tier enforcement via DI.
- **Offscreen `GraphicsLayer` capture at `1080×1920 px` (`Density(3f, fontScale = 1f)`) + 12-entry LRU cache (`ShareCardRenderCache`):** Inherits live locale/RTL/Compose Resources across all targets; PNG compression runs on `Dispatchers.Default`.
- **Deterministic fixed-hex poster canvas** invariant to device dark mode and Dynamic Type.
- **Sequenced `mainsa` `.country` card & `ProfileLinkCard` for follow-up PR** once `ProfileTheme`/`AvatarFrameSurface` land.

### PR #15 — `module/feature-profile-stories-stories` (`feature-profile-stories`, **MERGED**)
- **Canonical story share URL `https://onvo.me/story/{storyId}`** (fixes Bug #16).
- **Always-visible `+` badge** on `YourStoryRingCell` (independently tappable 26 dp target; fixes Bug #17 without doubling rail width).
- **`storiesFeatureModule` placed in `:ui`** (keeping `:presentation` Koin-free).
- **Self-contained `StoryIdentityToggle`** avoiding compile coupling on `feed-compose` (PR #20); `Surface` inside `AdaptiveBasicAlertDialog` to avoid nested Material `Dialog` windows.

### PR #16 — `module/feature-profile-stories-profile` (`feature-profile-stories`, **MERGED**)
- **Optional `StoriesRepository?` / `PostInteractionStore?` constructor defaults + `bindStoriesRepository`** for standalone `AppModules` compatibility.
- **`FlowRow` for 16 social links inside `LazyColumn`** (avoids nested `LazyVerticalGrid` infinite-height issues).
- **Unified `pointerInput` in `AvatarViewer`** (double-tap `1f ↔ 2f`, persistent pinch, drag-dismiss only at `scale <= 1.01f`, outside-tap dismiss).
- **Cached QR via `qrose` (`rememberQrCodePainter(link)`)** (fixes Bug #24); fixed baseline `NativeImageFiles.ios.kt` Skiko `try/finally` resource cleanup.

### PR #17 — `module/reconciler-migration-docs` (`reconciler`, **MERGED**)
- **Docs-only `docs/migration/**` ownership** updated continuously from open & merged PRs.

### PR #18 — `module/design-system-components` (`design-system`, **MERGED**)
- **Pure Compose `Canvas(ImageBitmap)` cropping in `ImageCropper`** with native platform JPEG/PNG encoders.
- **Pooled `VideoPlayerSurface`** (ExoPlayer on Android, `AVPlayerViewController`/`AVPlayer` on iOS) remembered per URL and released in `DisposableEffect.onDispose` (fixes Bug #8).
- **Resized `social_an.png` / `social_anghami.png` from 8333×8196 (767 KB) to 128×128 px (7 KB)** (fixes Bug #5).

### PR #19 — `module/ci-ios-linux` (`ci`, **MERGED**)
- **Pinned DarwinKit `v1.1.10` (`7aeb3aec...`) & `ui-test-actions` `v5.7.2` (`4fb33dc7...`)** with SHA-256 verification on all public tools/overlays.
- **Dual-mode licensed Apple input provisioning** (Mode A `age`-encrypted private GHCR OCI store or Mode B direct private HTTPS URLs) with `umask 077`, immediate post-extraction deletion, and `if: always()` scrubbing (`scrub-apple-inputs.sh`).
- **Dynamic `render-xtool-yml.py`** reading `Config.xcconfig`/`project.pbxproj` and auto-discovering `iosApp/iosApp/*.swift` + entitlements.

### PR #20 — `module/feed-compose-composers` (`feature-feed`, **MERGED**)
- **`ComposerLimits` standardized on v3 backend caps** (5,000 chars for posts/answers/quotes/edits/questions/replies; 300/1,000 for story captions/comments) with soft warning counter instead of silent truncation (fixes Bug #28).
- **Self-contained `AdaptiveBottomSheet` composers** matching iOS detents (`EditMessageSheet` medium, others large) with `Reset` on dispose.

### PR #21 — `module/foundation-legacy-prune` (`foundation`, **MERGED**)
- **Replaced `Md5PasswordHasher` in `DeviceFingerprintGeneratorImpl` with deterministic 128-bit FNV-1a hex digest** and `NoOpPasswordHasher` (v3 accepts plaintext over TLS).
- **Retained `QrHubIcons.kt` temporarily** until `PremiumRoot` replaces `StoriesAndPremiumRoots.kt`; left unowned `:domain`/`:data` Music/Drawing files for `core-data` cleanup after removing their DI bindings.

### PR #22 — `module/feed-detail-thread` (`feature-feed`, **MERGED**)
- **Decoupled presentation hooks on `ThreadDetailViewModel`** (`viewerIdentity`, `onRecordOpenEvent`, `onReplyAdded`) wired in `:ui` `ThreadDetailModule.kt` so `:presentation` stays Koin-free and standalone-testable.
- **`CenterAlignedTopAppBar` hosting `PostActionMenuButton` (`AdaptiveDropDown`)** so the shared menu renders natively on both iOS (`UIMenu`) and Android.
- **RTL-safe 2 dp Q&A connector rail via `drawBehind`.**

### PR #23 — `module/ci-android-e2e` (`ci`, **MERGED**)
- **Emulator boots before Gradle build** on 4-vCPU `ubuntu-24.04` runners so KVM/SwiftShader boot doesn't starve compilation.
- **40-char SHA pinning on all actions**; optional `GOOGLE_SERVICES_JSON` checked via shell `env:` (no `secrets.*` in step `if:`).

### PR #24 — `module/feature-feed-ui` (`feature-feed`, **MERGED**)
- **Inline Compose Timeline header** (since `AdaptiveTopBar` `iosTitle` is text-only and cannot host centered 38 dp `OnvoWordmark`); `BookmarksRoot` uses `AdaptiveTopBar`.
- **Hoisted single `PostActionsHost` at feed level** (with standalone fallback inside `ThreadCard`) to avoid mounting per-row modal hosts in long feeds.
- **Kept `@Deprecated HomeRoot` compat shim** until shell switches callers over.

### PR #25 — `module/platform-ios-bridges` (`platform-ios`, **MERGED**)
- **Direct `platform.Security` (`SecItem*`) wrapper in `IosKeychainStorage`** guaranteeing `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` and sharing read-only lookup for `LegacyIosSessionMigrator` (`me.onvo.app.tokens`).
- **Explicit non-suspend Kotlin callback interfaces for Swift ↔ Kotlin bridges (`IosBillingHost`, `IosPushHost`)** avoiding ObjC `KotlinBoolean` boxing and suspend-bridge issues on DarwinKit Linux builds.
- **Renamed `BillingProduct.description` → `productDescription`** avoiding ObjC `NSObject.description` collision.

### PR #26 — `module/foundation-docs` (`foundation`, **MERGED**)
- **Rewrote root `README.md` & `CLAUDE.md`** to document the post-migration v3/Nativra/DarwinKit steady state.

### PR #27 — `module/core-data-auth-cache` (`core-data`, **MERGED**)
- **Pure-Kotlin FIPS 180-4 `Sha256` + `expect`/`actual` platform disk storage** (`Android`/`Ios`/`DesktopResponseCacheStorage`) without adding Okio/crypto dependencies.
- **Optional defaulted `responseCache: ResponseCache? = null`** on repositories for zero-side-effect tests and backward-compatible DI.
- **Network-error-only fallback inside repository read paths** (`IOException`/`ConnectTimeoutException`/`SocketTimeoutException`) rather than synthesizing Ktor `HttpClientCall` internals.

### PR #28 — `module/feature-messaging-notifications` (`feature-messaging`, **MERGED**)
- **Integrated follow-requests state into `NotificationsViewModel`** for atomic badge updates and filter gating (`All` / `Follows`).
- **Explicit error & success feedback on "Turn off these notifications"** (replacing iOS silent `try?`).
- **Optional defaulted constructor params** preserving legacy 2-arg DI wiring until `messagingFeatureModule` activates.

### PR #29 — `module/ci-light-gate-nonblocking-baseline` (`ci`, **MERGED**)
- **Marked `ktlint` and `ios-klib` temporarily advisory in `ci-ok`** while `wrapper`, `android`, and `desktop` remain strictly gating until baseline fixes (PR #6, PR #16, baseline ktlint) land.

### PR #30 — `module/shell-ios-chrome` (`shell`, **MERGED**)
- **Non-interactive `PlatformTabBarOverlay` over Nativra `AdaptiveNavigationBar` on iOS:** Preserves real UIKit Liquid Glass `UITabBar` while rendering iOS red badges on Inbox/Notifications and the full-color 28 pt circular avatar on Profile (working around Nativra 1.0.0 lacking `UITabBarItem.badgeValue` and template-tinting `UIKitImage.Bitmap`).
- **Per-user `VerifyEmailDismissStore`** (`onvo_verify_dismissed_<userId>`; fixes Bug #7).
- **Ack-on-mount for server prompts + `http`/`https` allowlist** so blocked/malformed prompts never burn impression caps.

### PR #31 — `module/core-data-oauth-fixtures` (`core-data`, **MERGED**)
- **Common-Kotlin `OAuthAttempt` callback URI parser** using Ktor `decodeURLQueryComponent()`, strictly rejecting duplicate query params (`nonce`, `ott`), authority extras (`user:pass@`, `:port`), and any `error` query param (even empty).

### PR #32 — `module/feature-messaging-inbox` (`feature-messaging`, **MERGED**)
- **Dedicated `seenFlushScope` (`SupervisorJob() + dispatchers.io`)** for `markSeen` on dispose/clear so buffered 1–4 seen IDs are never cancelled by `viewModelScope` teardown (fixes Bug #10).
- **Kept legacy `InboxMessageCard`/`QuestionMenu`/`ShareProfileTag`** until `foundation` prunes `generic`.
- **Optional 4-decimal `lat`/`lng` coordinates row in `SenderInfoSheet`** with `inbox.senderInfo.precise` subtitle (fixes Bug #27).

### PR #33 — `module/feed-social-category-feed` (`feature-feed`, **MERGED**)
- **Standalone `CategoryFeedRoot.kt` PR** breaking the circular merge dependency between `ui/feature/social` (PR #13) and `ThreadFeed` (PR #24).

### PR #34 — `module/feature-settings-ui-and-premium` (`feature-settings`, **MERGED**)
- **Retained Restore Purchases (`premium.restore`) on iOS Plus paywall** per D-003 / Apple 3.1.1.
- **Exposed `OgLinkCardRoot` directly under Plus (`PremiumRoot`)** with inline fallback (fixes Bug #26 orphaned screen).
- **Narrow `PremiumBillingPort` interface in `:presentation`** bridged to `:platform`'s `BillingManager` in `:ui` (`PremiumModule.kt`), keeping `:presentation` independent of `:platform`.

### PR #35 — `module/core-data-demo-mode` (`core-data`, **MERGED**)
- **Promoted `libs.ktor.client.mock` to `commonMain` in `data/build.gradle.kts`** with `DemoModeEngine.create(): HttpClientEngineFactory<*>` (widened return type in `59d554a` so `:composeApp` does not need `ktor-client-mock` on its classpath) and isolated in-memory `DemoSecureStorage` pre-seeded as `@maya`.

### PR #36 — `module/design-system-nativra` (`design-system`, **MERGED**)
- **Runtime iOS 26+ gating (`NativeLiquidGlassSupport.ios.kt`):** Parses `UIDevice.currentDevice.systemVersion` directly (Nativra's `isIOS26OrAbove()` is `internal`) so `OnvoGlassButton`/`OnvoGlassIconButton` skip `Modifier.onvoGlass` on iOS 26+ and avoid double-drawing behind native Liquid Glass.

### PR #37 — `module/ci-e2e-demo-harness` (`ci`, **MERGED**)
- **Two-phase Auth → DemoMode E2E harness** (see D-006) using dual iOS DemoMode signal (`--env ONVO_DEMO=1` + `-- --demo`) matching `AppDelegate.swift` (PR #25) and Android `--ez onvo_demo true`.

---

### PR #38 — `module/reconciler-migration-docs-sync` (`reconciler`, **MERGED**)
- **Continuous docs sync:** Synchronized `docs/migration/{ARCHITECTURE,DECISIONS,PARITY,SECRETS}.md` with PRs #1–#37 and verbatim with `docs/ci-secrets.md`.

### PR #39 — `module/shell-app-root-and-di-wiring` (`shell`, **MERGED**)
- **DemoMode splash bypass (`minSplashMs = 0L` when `demoMode = true`):** Preserves the 1.6 s minimum splash for live users while making CI E2E DemoMode launches deterministic and fast.
- **Per-feature Koin modules included at `:composeApp` (`AppModules.kt`):** Keeps `:presentation` Koin-free while verifying all 10 feature modules (`auth`, `feed`, `threadDetail`, `compose`, `social`, `stories`, `profile`, `messaging`, `settings`, `premium`) across both production and DemoMode graphs in `DiGraphTest`.

### PR #40 — `module/shell-device-fingerprint-ios-klib` (`shell`, **MERGED**)
- **Resolved sole remaining `:composeApp` iOS klib error via `createDeviceFingerprintProvider()` `expect`/`actual`:** Kept the fix strictly inside `composeApp/**` (`androidMain`/`desktopMain`/`iosMain`) so `AppModules.kt:165` no longer assumes a common no-arg constructor on `:platform`'s `expect class DeviceFingerprintProvider`.

### PR #41 — `module/shell-auth-compact-spacing` (`shell`, **MERGED**)
- **Compact-screen `AuthRoot` layout fix:** Added bottom clearance / scrolling above the pinned `AuthFooter` so `"Sign in"` and `"Forgot password?"` never clip on compact E2E viewports (`01-auth.png`).

### PR #42 — `module/ci-strict-ios-and-e2e-rtl` (`ci`, **MERGED**)
- **Re-enabled strict `ios-klib` gating in `.github/workflows/ci.yml`:** Removed `continue-on-error` and promoted `ios-klib` back into `GATING_RESULTS` in `ci-ok` once all 7 modules compiled cleanly on Linux (`iosArm64` + `iosSimulatorArm64`); only `ktlint` remains advisory on untouched baseline files.
- **Timeline Appearance/Theme E2E RTL flow (`e2e/scenarios.py`):** Taps the Timeline header Appearance button → selects `العربية` in `AppearanceSheet` → dismisses via `تم`/`Done` → asserts Arabic script and RTL tab ordering (`rtl_verified: true`, 5/5 scenarios with 0 skips).

### PR #43 — `module/feature-messaging-e2e-visual-fixes` (`feature-messaging`, **MERGED**)
- **Eliminated dark-mode `SwipeToDismissBox` background bleed (`NotificationsRoot`, `NotificationItem`, `InboxRoot`, `InboxCards`):** Gated swipe `backgroundContent` strictly to active `EndToStart` swipes and composited 55%-alpha `OnvoColor.cardFill.compositeOver(OnvoColor.systemGroupedBackground)` onto an opaque foreground card.
- **Fixed dark-mode `AdaptiveTabRow` contrast in `InboxRoot`:** Replaced white-on-white pill colors with explicit semantic tokens (`tertiarySystemFill`, `secondarySystemGroupedBackground`, `label`, `secondaryLabel`).

### PR #44 — `module/feature-profile-stories-self-fix` (`feature-profile-stories`, **MERGED**)
- **Resolved self identity from `StatusRepository` + `isRoot` tab flag (`ProfileViewModel.updateSelfIdentity`, `StoriesViewModel.bindCurrentUser`):** Ensures the signed-in user's own Profile tab (`@maya`) renders self actions (`Edit profile | Share`) and own story ring even before `UserRepository.currentUser` emits, while preserving existing VM constructors via defaulted `StatusRepository` injection.

### PR #45 — `module/feature-feed-refreshable-width` (`feature-feed`, **MERGED**)
- **Added `.fillMaxWidth()` to `Refreshable` in `TimelineRoot` and `ThreadDetailRoot`:** Prevented 0 px width collapse caused by `Refreshable`'s `Box(Modifier.matchParentSize())` when `OnvoRefreshIndicator` returns early, restoring `StoriesRow`, Timeline `ThreadCard`s, and `ThreadDetail` (`02-tab-timeline.png` & `07-thread-detail.png`), and aligned the Timeline Appearance button `contentDescription` to `tr("appearance.title")`.

---

### Post-Migration Pure-iOS Reference Pass (`ce8c2cb` → `5b4a048`, **ON `main`**)
- **Purged 82 leftover `apps/android` legacy files (~10,000 LOC):** Removed dead `Drawing*`, `Music*`, `StubRepositories`/`AdsRepository`, `GenericViewModels`, `MiscViewModels`, `SendBox*`, `MyComments*`, legacy `HomeRoot`/`PostHeader`/`PostFooter`/`StoriesStrip`/`MovieCard`, `LegacyAuthCompat`, deprecated compat overloads, and non-iOS routes (`MyComments`, `ProfileTheme`, `ProfileCharm`, `Subscription`, `SettingsDeleteAccount`) so the entire KMP codebase reflects `apps/ios` (production) exclusively.
- **Shared `OnvoSegmentedControl` (`AdaptiveTabRow` dark/light parity):** Standardized all 8 segmented pickers across Inbox, Appearance, Settings, Catalog, FollowList, and PeopleList with UIKit dark-mode thumb contrast (`#545458` on `tertiarySystemFill`).
- **Vivid `GlassVariant.Tinted`:** Replaced muted dark-grey base under 30% tint with rich tinted glass (`variant.color` @ 0.88/0.92 + specular sheen + hairline rim) matching iOS 26 tinted Liquid Glass FABs and Send buttons.
- **BiDi LTR handle isolation (`ltrHandle`):** Wrapped all `@username` surfaces in Unicode LTR isolate (`U+2066`…`U+2069`) so Arabic RTL renders `@noah` / `@sara_r` instead of `noah@` / `sara_r@`.

---

### Live Side-by-Side Swift vs. KMP Parity Remediation (`d3a14b7` → `408e7cd`, **ON `main`**)
Visual & functional diffing against live untouched production Swift (`Apdelrahman1911/onvo-apple-inputs-staging`) against `https://api.onvo.me/v3` caught and fixed 12 real production bugs:
1. **Production v3 feed/thread contract (`FeedRepositoryImpl.kt`):** Production `GET /v3/users/:id/posts` and `GET /v3/posts/:id` omit `is_root` and `counts.views`. Ported Swift's `ThreadAdapter` default (`isRoot != false` on non-comment feeds and authored/ask fallback in `fetchThread`), restoring live Profile posts and Thread Detail (zero 404s).
2. **Graceful `/v3/follow-requests` 404 handling (`UserRepositoryImpl.kt`):** Returns empty page on HTTP `404` when follow-requests route is unmounted on prod, eliminating the spurious error box on Notifications.
3. **Edge-to-edge SwiftUI hosting (`iOSApp.swift`):** Switched `ComposeView().ignoresSafeArea(.keyboard)` → `.ignoresSafeArea()` so Compose owns top/bottom safe-area insets (eliminated 62 pt white top bar on Auth/ForgotPassword and aligned Auth 1:1 with Swift, SSIM `0.982`).
4. **Top `VerifyEmailBanner` safe-area & inset consumption (`VerifyEmailBanner.kt`, `OnvoNavHost.kt`):** Added `statusBarsPadding()` to `VerifyEmailBanner`, `consumeWindowInsets(WindowInsets.statusBars)` on `AdaptiveScaffold` below it, compact `CircleShape` `28.dp` Verify pill, and hid banner during Settings routes.
5. **Liquid Glass Light-mode & Tinted contrast (`GlassKit.kt`, `GlassControls.kt`, `AuthRoot.kt`, `ForgotPasswordRoot.kt`):** Brightened Light-mode `GlassVariant.Regular` to crisp `Color.White @ 0.92`, fixed `GlassVariant.Tinted` white-sheen washout (`sheenAlpha = 0.16f`) and `liquidGlassColorsFor(Tinted)` (`0.22f` → `0.96f`) so all Follow/FAB/CTA pills match Swift `#6D3DF5`, matched `AuthView.swift` spacing/40dp Help circle, and matched iOS 26 `26.dp` grouped form radius on `ForgotPasswordRoot`.
6. **Error alert & nav chrome parity (`ToastHost.kt`, `TimelineRoot.kt`, `ThreadDetailRoot.kt`, `AccountAndAuthRoots.kt`):** Omitted redundant `"Something went wrong"` header on error alerts (`SSIM 0.985`), added Liquid Glass circles to Timeline Bookmarks + ThreadDetail Back/More buttons, made Compose FAB solid `OnvoColor.brand`, and set `"Deactivate account"` to `OnvoColor.label`.
7. **ShareSheet & On-Demand Card PNG Rasterization (`ShareSheet.kt`, `ShareCardRenderer.kt`):** Replaced black bitmap preview with live scaled WYSIWYG `ShareCardView`, matched glass `"Done"` capsule + `@username` profile subtitle, and deferred `1080×1920` `GraphicsLayer.toImageBitmap()` strictly to on-demand export clicks with a 4 s timeout (eliminating Android SwiftShader GPU readback stalls while preserving instant 60 fps browsing across all 12 templates).
8. **`ONVO Plus` graceful simulator paywall & hero bloom (`PremiumRoot.kt`, `PremiumViewModel.kt`):** Replaced rectangular `.blur(60.dp)` box with layout-free `Modifier.drawBehind` radial gradient glow and removed unsolicited simulator StoreKit error alert on open (still validates & alerts on Subscribe).
9. **RTL `Discover` large title (`SearchRoot.kt`):** Replaced UIKit `AdaptiveTopBar` large title (which ignored in-app Compose RTL switching) with Compose `largeTitle` so `استكشف` right-aligns cleanly in Arabic RTL.
10. **Android KVM emulator networking (`scripts/ci/boot-android-emulator.sh`):** Added `-dns-server 8.8.8.8,1.1.1.1` and `svc wifi/data enable` so Android API 35 KVM runners reliably resolve `api.onvo.me`.
- **Pixel-level iOS UI & wiring parity:** Fixed `ProfileTabAvatar` fallback icon (`person.crop.circle` instead of blank circle), prevented tab label truncation, removed the un-iOS inline `...` button on `NotificationItem` (matching `NotificationsView.swift` long-press + swipe), fixed Discover `CategoryTile` and Auth placeholder typography, wired `YourAccountRoot` → `EditFieldView` initial values, passed `guestAvatarUrl` to story `ShareSheet`, enabled live Light/Dark toggling in DemoMode, and guarded `StoreKitBridge.reconcileInBackground()` in `iOSApp.swift` during DemoMode.

### iOS-on-Linux (`darwinkit` + `xtool` + `x86sim` + `ui-test-actions`) End-to-End Verification (`fb2c45b` → `b77f9d9`, **ON `main`**)
- **Private Encrypted Apple Inputs Store (`ci/apple-linux/inputs.lock` + `ci/apple-linux/age-recipient.txt`):** Staged Xcode 26.6 (`iPhoneSimulator26.5.sdk` + `XcodeSystemResources.pkg`) in a private `age` v1.4.0 post-quantum encrypted GHCR package (`ghcr.io/apdelrahman1911/onvo-apple-inputs-vault`, verified HTTP 401 anonymous-denied before & after upload) via a private staging helper repo (`Apdelrahman1911/onvo-apple-inputs-staging`), keeping `ONVO-me/onvo-mobile` and `Apdelrahman1911/onvo-mobile` 100% public with zero committed secrets or Apple binaries.
- **Static `ComposeApp` Resource Packaging & `PlistSanityCheck` (`render-xtool-yml.py`, `verify-ios-bundle.py`, `Info.plist`, `AppIcon.appiconset`):** Wired `composeResourcesTask: ":composeApp:{gradleTarget}AggregateResources"` + `composeResourcesPath` into `xtool.yml`, enforced non-zero Compose resources in `verify-ios-bundle.py`, added `CADisableMinimumFrameDurationOnPhone = true` for Compose Multiplatform's iOS `PlistSanityCheck`, and bundled the production `AppIcon.png` (`has_assets_car: true`, `compose_resource_dirs: 2`).
- **Native UIKit iOS 26 Liquid Glass `UITabBar` (`ui/src/iosMain/.../IosTabBar.ios.kt`):** Replaced the Compose `PlatformTabBarOverlay` (which was hidden underneath `placedAsOverlay = true` UIKit bars) with a direct native `UITabBar` implementation featuring transparent iOS 26 Liquid Glass appearance, real native `UITabBarItem.badgeValue` on Inbox & Notifications, full-color 28 pt circular avatar (`UIImageRenderingModeAlwaysOriginal`, falling back to `person.crop.circle`) on Profile, RTL `semanticContentAttribute`, and `overrideUserInterfaceStyle`.
- **Eliminated Double Status-Bar Top Inset (`OnvoNavHost.kt`, `ComposerComponents.kt`):** Passed `contentWindowInsets = WindowInsets(0, 0, 0, 0)` on the outer `AdaptiveScaffold` and sheet `AdaptiveTopBar` because every child screen already handles its own `statusBars` inset, removing ~59 pt of redundant black space above iOS and Android headers.
- **Verified Live E2E on Both Platforms (`b77f9d9`):**
  - **Light CI (`51048267872`):** PASS (Gradle wrapper, Android `assembleDebug`, Desktop compile + JVM tests, strict `ios-klib` gating across all 7 modules for `iosArm64` + `iosSimulatorArm64`).
  - **Android API 35 KVM E2E (`51048267765`):** PASS (**6/6 scenarios, 0 skips**, `rtl_verified: true`).
  - **iOS on Linux `x86sim` E2E (`51048267909`):** PASS (**6/6 scenarios, 0 skips, 0 app crashes**, `rtl_verified: true`, `arabic=True rtl_tabs=True`, `has_assets_car: true`, `compose_resource_dirs: 2`, all screenshots visually verified).

### Visual Twin & Data-Binding Polish Pass (`bcf8799` → `c69bde9`, **ON `main`**)
Following direct side-by-side `Diff x3` visual inspection against `swift-ios-ref` (while keeping the user-approved full-screen pushed presentation for `Account` and `Blocked words`):
1. **Floating Edge-to-Edge `UITabBar` & Filled SF Symbols (`IosTabBar*.kt`, `OnvoNavHost.kt`, tabbed roots):** Mounted `OnvoBottomTabBar` as a floating overlay on iOS (`LocalTabBarOverlayBottomPadding = 96.dp`) instead of `AdaptiveScaffold(bottomBar = ...)`, eliminating the ~95 pt opaque bottom clipping block so all tabbed feeds scroll edge-to-edge behind the Liquid Glass pill; removed double `.windowInsetsPadding(WindowInsets.navigationBars)` on `UIKitView` (lowering the pill onto Swift's exact resting pixel); switched unselected `UITabBarItem` icons to filled SF Symbols (`house.fill`, `safari.fill`, `tray.fill`, `bell.fill`, `person.crop.circle.fill`).
2. **`VerifyEmailBanner` Visual Polish (`VerifyEmailBanner.kt`):** Outlined `Icons.Outlined.MarkEmailUnread` inside a bordered lavender square, `CupertinoIcons.checkmarkSealFill`, and compact `CircleShape` `Verify` pill.
3. **`Discover` Exact SF Symbols, Dark Indigo Tiles & `.searchable` Parity (`SearchRoot.kt`, `OnvoSfVectors.kt`, `UserRow.kt`, `FollowableUserRow.kt`, `VerifiedBadge.kt`):** Removed permanent landing search bar (pull-down reveals `AdaptiveSearchBar` matching Swift `.searchable`), added crisp SF Symbol vectors (`cpu`, `chart.line.uptrend.xyaxis`, `film`, `sportscourt`, `safari`), trailing disclosure chevrons on every category tile and suggested user row, hairline divider below row 3, dark-mode `#171528` indigo-tinted tiles, compact `31.dp` `Follow` pill, and solid scalloped `checkmark.seal.fill`.
4. **`Profile`, `ThreadCard` & RTL BiDi Truncation (`ProfileRoot.kt`, `ThreadCard.kt`):** Replaced globe with `SafariCompass` (`safari`), added `.autoDirection()` and `TextDirection.Ltr` on display names & `@handles` fixing backwards RTL ellipses (`ONVO QA Pri…`, `@onvo_qa_90…`).
5. **`Inbox`, `Notifications` & `Composer` Parity (`InboxRoot.kt`, `InboxCards.kt`, `OnvoSegmentedControl.kt`, `NotificationsRoot.kt`, `NotificationsRepositoryImpl.kt`, `ComposeSheet.kt`, `ComposerComponents.kt`):** Replaced `AdaptiveTabRow` with a crisp `32.dp` capsule `OnvoSegmentedControl` (zero text clipping), switched Inbox FAB to `square.and.arrow.up` (`54.dp`), smoothed card corners to `20.dp` with compact `Reply` capsules, matched Swift's legacy notification destination fallback (`targetId` when `destination` is omitted while keeping explicit `destination: null` authoritative — resolving `"This content is no longer available."`), and styled `ComposeSheet`'s `Movies and songs` + `Everyone ⌄` in primary `label` color.
6. **`Thread Detail` Root Resolution & Chrome (`FeedRepositoryImpl.kt`, `ThreadDetailRoot.kt`, `ThreadDetailComposer.kt`):** Removed `|| question != null` from `toPost()` `isRoot` heuristic (live `/v3/posts/:id` embeds `question` on reply rows, which had promoted the peer reply to `FocusedPost`), enlarged `IdentityAvatarButton` to `38.dp`, and sharpened `<` / `...` glass circles.
7. **`Settings`, `Account` & `Blocked words` (Full-Screen Kept) (`SettingsComponents.kt`, `SettingsRoot.kt`, `AccountAndAuthRoots.kt`, `SafetyAndPrefsRoots.kt`):** Bold large `"Settings"` / `"الإعدادات"` title, sentence-case `SettingsGroupCard` headers, `22.dp` card radius, `14.dp` row padding, hairline nav bar divider, fixed narrow-screen Android `"Email"` wrapping, primary-label `Gender` with `chevron.up.chevron.down`, and full-capsule `CircleShape` `Add a word...` bar.
8. **`AuthRoot` & Android Compact Error Dialog (`AuthRoot.kt`, `ToastHost.kt`, `GlassKit.kt`):** Non-IME `BoxWithConstraints` compact-height Android layout (`!floatsTabBarOverContent() && maxHeight < 700.dp`) eliminating footer overlap without triggering mid-focus iOS IME resizing, darker `19.dp` Help dots, `18.dp` eye icon, crisper Light-mode glass rims, and a compact centered Android/Desktop error `Dialog` (preserving native iOS `UIAlertController`).
9. **Deterministic E2E & Cleanup (`e2e/seed_live.py`, `e2e/live_suite.py`, `e2e/scenarios.py`):** Fixed `[E2E-TEMP]` hard deletion via `DELETE /v3/messages` (`{"ids": [...]}`), synchronized `VerifyEmailBanner` dismissal before Arabic RTL captures, added iOS left-edge swipe pop on pushed screens, scrolled Profile to top before `29`/`48`, and avoided tapping `"Continue with Apple"` in Android `dismiss_keyboard()`.

---

## 3. ONVO 4.0 Unified Upgrade Decisions (PR #47, `feat/onvo-4.0-migration`)

Upgrading `ONVO-me/onvo-mobile` from v3.1.1 (`ab6b5e8`) to full ONVO 4.0 parity (`ONVO-me/onvo@4f94027a..7fa4c71d`, 38 Gradle modules) required the following engineering decisions and production bug fixes:

1. **Fixed Upstream P0 Frame-1 Startup Crash (`AuthFeature.kt`, `DiGraphTest.kt` — `81b616f`):** Both `AgentsFeature` and `AuthFeature` registered `Sheet.Authorize`, causing `Screens(features)` → `SheetScope.register` to throw `IllegalStateException: Two features offer Authorize` on frame 1 on both Android and iOS. Removed the duplicate registration from `AuthFeature` (preserving the richer `AgentsFeature` owner) and locked the invariant with `DiGraphTest.screensRegisterWithoutDuplicates()`.
2. **Fixed Upstream P0 Build Tab DI Crash (`PlatformModule.kt`, `DiGraphTest.kt` — `6be6888`):** `BuildRoot.kt` (`AppTab.Build`) called `koinInject<MediaFiles>()`, which was never registered in `PlatformModule.kt`, crashing the Build tab with `NoDefinitionFoundException` on both iOS and Android. Bound `MediaFiles` (`PlatformMedia.files`) and `MediaExporter` (`PlatformMedia.exporter`) in `PlatformModule.kt` and locked it with `DiGraphTest.composableInjectedPlatformBridgesAreBound()`.
3. **Native Sign in with Apple on iOS Welcome (App Store Guideline 4.8 — `d3eec60`):** Upstream Android-only `data.account.AuthRepositoryImpl` hardcoded `providers = [Google, Twitter]`. Added `AppleSignInLauncher.isAvailable` (`true` on `IosAppleSignInLauncher`, `false` on Android/Desktop), wired `appleSignIn = get()` into `AccountModule.kt` and `POST /v3/auth/apple` (`{"identity_token": ...}`), and updated `ProviderButtons` (`WayInButton.kt`) so iOS renders a full-width `"Continue with Apple"` pill directly beneath `"Continue with email"` and above `[Google] [X]` (unit-tested in `AuthRepositoryTest.appleSignInIsOfferedAndExchangedWhenAvailable`).
4. **Dual-Platform Billing & App Store Compliance:** Preserved StoreKit 2 (`StoreKitBridge.swift`, fixed Kotlin/Native `BillingProduct(..., offerToken: nil)` signature in `77dde67`) + explicit **Restore Purchases** on iOS (Guideline 3.1.1), added Android Google Play Billing (`POST /v3/subscriptions/google`, `onvo_plus` with `monthly`/`annual`), and kept the `Creator` tab gated on server-returned Creator tier metadata (Guideline 2.1).
5. **Security & Public-Repo Hygiene:** Scrubbed the upstream YouTube Data API key from source (externalized via build config/env), kept ATT removed, cleared push tokens on sign-out, preserved `LegacyIosSessionMigrator` + Keychain `me.onvo.secure`, and initialized `OnvoImages.install()` + `koin.startBackground(...)` + `setUnhandledExceptionHook` in `MainViewController.kt` (`919d64f`).
6. **Skiko & Android Emulator GPU Stability:**
   - Added `supportsDropShadow` (`GlassQuality.kt`) to prevent headless JVM Skiko segfaults in Compose UI tests and fixed `GlassTone` dark contrast.
   - Added `isSoftwareEmulator()` in `GlassQuality.android.kt` (`063523f`) so Android software emulators (`ranchu`/`goldfish`/`sdk_gphone`) use `GlassQuality.Solid` while physical Android 13+ devices retain full `GlassQuality.Lens` AGSL shaders.
   - Switched `scripts/ci/boot-android-emulator.sh` (`230373a`) from `-gpu swiftshader_indirect` to `-gpu swangle_indirect -feature -Vulkan` with `-memory 4096` and a `dumpsys connectivity VALIDATED` boot wait, resolving the known Android API 35 `ubuntu-24.04` `libOpenglRender.so` exit-139 segfault when rendering Games Store covers.
7. **Live E2E Matrix & Harness Hardening (`e2e/live_suite.py`, `e2e/config.py`):** Updated selectors and flows for ONVO 4.0's 5-tab shell (`Home | Games | Build | Inbox | You`), `onvo://profile/<handle>` deep links, `IdentifierStep` / `PasswordStep` strict guards + editable-field redaction in diagnostics, modal sheet scrim filtering in `_find_exact_top_back`, and native `adb shell input keyevent 4` / `swipe` on Android.

---

## 4. Post-Migration Status

All v3.1.1 migration PRs (#1–#46) and the **ONVO 4.0 unified upgrade (PR #47)** are verified 100% green across `CI` (`51969281755`), `kmp-ios` live `x86sim` (`51970824736`, 8/8 domains, 40 screenshots, `rtl_verified: true`, 0 crashes), and `kmp-android` live API 35 KVM (`51969279209`, 8/8 domains, 29 screenshots, 0 crashes, teardown clean).
