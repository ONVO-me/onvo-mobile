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

## 3. Post-Migration Status

All 45 migration PRs (#1–#45) are merged on `main` and verified green end-to-end:
- **Light CI (`50544240172`):** PASS (including strict `ios-klib` gating across all 7 modules for `iosArm64` + `iosSimulatorArm64`).
- **Android API 35 KVM E2E (`50544240175`):** PASS (5/5 scenarios, 0 skips, Arabic RTL verified, 8/8 screenshots).
- **iOS on Linux (`50544240206`):** PASS preflight (heavy `x86sim` job skipped cleanly pending public-repo Apple SDK Actions secrets).
