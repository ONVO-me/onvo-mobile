# ONVO Mobile — Architectural & Technical Decisions Ledger

This document compiles every non-obvious technical decision recorded across PR `"Decisions"` sections and swarm-wide architectural rulings during the iOS → KMP migration. Updated continuously as PRs open and merge.

---

## 1. Cross-Cutting & Scope Decisions

### D-001: Unified Compose Multiplatform + Nativra 1.0.0 Architecture
- **Source:** Migration Plan §1.3 & Board #24
- **Decision:** Build one shared Kotlin/Compose Multiplatform app in `ONVO-me/onvo-mobile` across Android, iOS, and Desktop, using **Nativra 1.0.0** (`io.github.nativra:nativra-*`) for native UIKit/Liquid Glass controls, sheets, dialogs, bars, switches, pickers, share sheets, and WebViews while keeping 100% look, feel, and UX parity with the shipping SwiftUI iOS client (`apps/ios`).
- **Rationale:** Eliminates maintaining parallel SwiftUI and Compose UI layers while avoiding non-native-feeling Compose chrome on iOS 26.

### D-002: Design System Resources & i18n JSON Location (`:ui` instead of `:composeApp`)
- **Source:** `@design-system` Contract (Board #45)
- **Decision:** Place shared i18n JSON dictionaries (`en.json`, `ar.json`), brand fonts, and design-system drawables in `ui/src/commonMain/composeResources` (generated `me.onvo.ui.resources.Res`) rather than `:composeApp`.
- **Rationale:** `:ui` cannot depend on `:composeApp`, so feature screens inside `:ui` could not directly resolve `Res` if assets remained in `:composeApp`. Hosting resources in `:ui` makes `Res` directly visible to all feature packages without `CompositionLocal` indirection boilerplate.

### D-003: Keep Restore Purchases Button on iOS Plus Paywall (Apple Guideline 3.1.1)
- **Source:** `@coordinator` Ruling (Board #93, resolving reconciler conflict #89/#91)
- **Decision:** **Keep** the explicit **Restore Purchases** button on `PremiumRoot` on iOS, overriding `ONVO-me/onvo@mainsa`'s `docs/plus-subscribe-only.md` which removed Restore from the paywall.
- **Rationale:** Apple App Review Guideline 3.1.1 strictly requires a user-accessible restore mechanism for auto-renewable subscriptions. Retains `main@4f94027a`'s StoreKit 2 + Oblien Stripe billing flow while selectively folding in `mainsa`'s bug fixes (`SessionSettingsModel`, locale-formatted prices, `ProfileTheme`/`ProfileCharm` with graceful fallback).

### D-004: Branch Reconciliation Scope (`origin/mainsa` vs `origin/main@4f94027a`)
- **Source:** Reconciler Report `06-branch-reconciliation.md` & `@coordinator` Ruling (Board #93)
- **Decision:**
  - **Exclude** Reflx AI / LLMProxy (deliberately deleted in `3655066`), tracked PR #9 secrets (`apps/api/.env.example`, `apps/api/assets/firebase.json`), retired seasonal Saudi National Day event, and old RevenueCat stubs from `ONVO-me/onvo-kmp@testing`.
  - **Exclude** Drawing Studio (`DrawingHtml.kt`) and `TrendingDrawings` from the migration scope (retiring RN-legacy drawing bloat; `/feed/drawings/trending` is absent from `main`'s `apps/api`).
  - **Preserve** all `main@4f94027a` Dec 18 work (private follow requests, Oblien Stripe checkout + webhook signing, `uploads/status/:id` polling, Catalog picker, `OAuthAttempt` nonce validation, `ThreadNavigationTests`).
  - **Port** high-value `mainsa` bug fixes & features (PR #7 profile pagination fix, neutral profile header, `InboxSeenTracker`/`InboxReceivedState`, Notifications day sections, canonical fonts, ~365 non-AI i18n keys, `ServerPromptController`, `PushRecipientGate`, and `ProfileTheme`/`ProfileCharm`/Country card with graceful 404/null fallback) either inline or as immediate PR 2 follow-ups after core `main` parity PRs land.

### D-005: Zero-Secret Public Repository & Review-Before-CI Gate
- **Source:** Board #24 (RULES #4, #5)
- **Decision:** `ONVO-me/onvo-mobile` is public. No Firebase configs (`GoogleService-Info.plist`, `google-services.json`), signing keystores, API tokens, or licensed Apple SDK/Xcode/simulator inputs may ever be committed, logged, or uploaded as CI artifacts. Every PR requires `@reviewer` inspection and the `review-approved` label before CI runs.
- **Rationale:** Protects secrets and licensed Apple materials while catching compilation, ownership, and parity errors by inspection before spending CI minutes.

---

## 2. Decisions Compiled from PRs

### PR #1 — `module/ci-light-gate` (`ci`, `review-approved`)
*ci: add review-gated light CI workflow (light-gate)*
- **Review-gated concurrency split:** PR runs passing the `review-approved` gate share `ci-<pr>-run` (`cancel-in-progress: true`); no-op / unrelated-label runs use `ci-<pr>-noop-<run_id>` so adding labels like `heavy-ci` cannot cancel an active light-CI run. (`unlabeled` event synced so removing `changes-requested` on a `review-approved` PR triggers CI cleanly.)
- **JDK 21 everywhere in CI:** Matches `gradle/gradle-daemon-jvm.properties` (`toolchainVersion=21`) and Desktop `jpackage` expectations, while Kotlin/Android bytecode targets remain JVM 17 per convention plugins.
- **Gradle cache read-only on PRs:** `gradle/actions/setup-gradle` writes cache entries only on `refs/heads/main`, avoiding cache pollution from unmerged PR branches.
- **iOS klib cross-compilation on Linux:** Runs `-Pkotlin.native.enableKlibsCrossCompilation=true compileIosMainKotlinMetadata compileKotlinIosArm64 compileKotlinIosSimulatorArm64` in light CI to type-check `iosMain` and `expect`/`actual` pairs without Apple SDK inputs; native framework linking + `x86sim` E2E live in the separate `ios-linux` workflow.

### PR #2 — `module/foundation-toolchain` (`foundation`, open)
*chore(build): upgrade toolchain to Kotlin 2.4.21 / CMP 1.12.2 / AGP 9.4.0 / Gradle 9.7.1 + wire Nativra 1.0.0*
- **Kotlin `2.4.21` + CMP `1.12.2` + AGP `9.4.0` + Gradle `9.7.1`:** Matches both DarwinKit `v1.1.10` (`kotlin-2.4.21.patch` for Linux iOS linking) and Nativra 1.0.0's build matrix. Verified via AGP 9.4.0 bytecode that `android.builtInKotlin=false` and `android.newDsl=false` remain `SoftlyEnforced(VERSION_10_0)`, allowing existing `com.android.library` KMP modules to keep building without a disruptive DSL rewrite.
- **`android-compileSdk = 37`:** Raised from 36 because `io.github.nativra:nativra-ui-android:1.0.0` declares `minCompileSdk=37` in `aar-metadata.properties`. `targetSdk` remains `36`.
- **`:platform` switched to `onvo.kmp.compose.android.library`:** Nativra's `nativra-share`, `nativra-file-picker`, and `nativra-webview` expose `@Composable` launchers/components; enabling Compose on `:platform` lets `platform-ios` wrap and expose them via `api(...)` to `:ui`.
- **Temporary retention of `compose-webview-multiplatform`:** Kept in PR #2 while `PortableDrawingCanvas.kt` (deleted in foundation PR 2) and `BrowserRoot.kt` still import it; dropped once both are removed/migrated to `nativra-webview`.
- **Static analysis versions (`detekt 1.23.8`, `ktlint-gradle 15.0.1` + `ktlint 1.5.0` CLI):** `ktlint-gradle 15.0.1` adds Gradle 9 + Kotlin 2.4 support without changing existing `ktlint 1.5.0` formatting rules; `detekt 1.23.8` stays on the stable 1.x plugin DSL rather than pre-release 2.0 alpha.

### PR #3 — `module/feature-feed-presentation` (`feature-feed`, open)
*presentation(home): timeline explore fallback, seen batching, retryable paging, ThreadListViewModel*
- **Source-compatible `HomeViewModel` constructor:** Kept the 4-argument constructor compatible with existing `AppModules.kt` and `ComposeParityTest.kt` by adding optional trailing `exploreFetcher` and `seenFlusher` hooks; once `core-data` lands `FeedRepository.fetchExplore`, `markSeen`, and `recordFeedEvents`, DI will wire them directly.
- **Pagination error guard:** Blocked automatic scroll-triggered `LoadMore` while `loadMoreError != null` so scrolling near the bottom does not tight-loop failed requests; explicit `RetryLoadMore` clears the error and retries from the exact same cursor.
- **Separation of `SeenBatcher` vs `QualifiedPostViews`:** Kept 8-card `feed/seen` batching separate from qualified dwell-time `feed/views` tracking so ranking impressions and qualified views never conflate.

### PR #4 — `module/shell-routes-and-backstack` (`shell`, open)
*shell: @Serializable OnvoRoute, saved back stacks, and iOS edge swipe-back*
- **Nav3 (`androidx.navigation3`) over `nativra-navigation` for route stacks:** Nativra 1.0.0's `AdaptiveNavHostController` explicitly documents that it does not provide UIKit interactive back, per-entry ViewModelStores, or lifecycle owners. Keeping Nav3 (`NavDisplay` + `rememberViewModelStoreNavEntryDecorator` + `rememberSaveableStateHolderNavEntryDecorator`) paired with `Modifier.platformEdgeSwipeBack` on iOS and Nativra `AdaptiveScaffold`/`AdaptiveNavigationBar` delivers native UIKit tab bar + per-entry ViewModel scoping + iOS edge swipe-back + process-death persistence.
- **Custom `ReportTargetSerializer` in `Routes.kt`:** Because `ReportTarget` lives in `:domain` without `@Serializable`, serializing via its stable `wire` string keeps `Report(targetId, targetType)` strictly typed without cross-module serializer coupling.
- **Compact `@SerialName` keys + corrupt-payload fallback:** Prevents oversized `SavedStateRegistry` bundles on Android and ensures future route removals never crash on cold restore after an upgrade.

### PR #5 — `module/design-system-contract` (`design-system`, open)
*feat(ui): iOS design-system contract, i18n engine, glass kit, and brand assets*
- **Resources placed in `ui/src/commonMain/composeResources` (`me.onvo.ui.resources.Res`):** See D-002; makes all 1,110 EN/AR i18n keys (687 `main` + 18 `LSeed` + 35 feature-requested + 370 non-AI `mainsa` keys; 169 `ai.*` excluded) and brand assets directly visible across `:ui`.
- **Backward compatibility during migration:** Legacy `OnvoTheme.colors`/`spacing`/`typography` and `LightPalette`/`DarkPalette` stay intact (`@Deprecated`) so unmigrated screens and `ThemeAppearanceTest` continue compiling.
- **Nativra Liquid Glass & `AdaptiveAlertDialog` deferred to PR 2:** Public signatures (`OnvoGlassButton`, `OnvoGlassIconButton`, `OnvoToastHost`) lock now; internal renderers swap to Nativra once PR #2 (`foundation-toolchain`) merges.

### PR #6 — `module/core-data-media-upload` (`core-data` / `media-upload`, open)
*feat(media): pixel-accurate downscale contract and presigned CDN upload pipeline*
- **202 poll exhaustion maps to `AppError.Network.Timeout`:** Replaces the misleading `AppError.Network.Serialization()` when 20 polling attempts (30 s) elapse without `ready == true`.
- **`MediaRepository` defaults throw `UnsupportedOperationException` instead of 501:** Removes stale `ClientError(501)` defaults while preserving non-abstract defaults so partial test fakes in `:presentation:commonTest` continue compiling.
- **Post-downscale MIME sniffing + lossless PNG path preserved:** `uploadImage` sniffs post-downscale bytes so `ImageDownscaler.PassThrough` advertises true MIME types until `:platform` binds `ImageResizer`, while `uploadPng` bypasses JPEG re-encoding.
- **6 MiB upload byte cap (`MAX_UPLOAD_BYTES`) & explicit `TextContent`:** Matches `uploads.routes.ts` (`PermitBody.file.size.maximum`) and works with or without Ktor `ContentNegotiation`.

### PR #7 — `module/feature-settings-presentation-logic` (`feature-settings`, open)
*feat(settings,premium): core presentation logic, iOS bug fixes & ViewModels*
- **Local ↔ UTC schedule conversion (`ScheduleTimeCodec`):** Converts user-selected local wall times to UTC `HH:mm` on save and back on display (backend `schedules.service.ts` evaluates UTC), surfacing local `UTC±HH:MM` offset in the footer (fixes iOS bug #14).
- **Wide-gamut Display P3 color clamping (`OgColorHex`):** Sanitizes `NaN` and clamps RGB floats into `[0f, 1f]` before 8-bit `#RRGGBB` quantization (fixes iOS bug #26).
- **Standalone compile safety:** Leaves legacy 1-arg `SettingsViewModel` untouched in PR #7 until `@shell` DI migrates.

### PR #8 — `module/core-data-domain-logic` (`core-data` / `domain-logic`, open)
*feat(core,domain): DeepLinkParser, AppEvents, ThreadAdapter, PostShareFormatter, and localized RelativeTime*
- **Adopted `DeepLink` / `DeepLinkTarget` / `PendingDeepLinks` naming** per shell/core-data contract (#43/#44) with covariant `parsePush(data: Map<String, String?>)`.
- **Nullable `ThreadNode<T>.isRoot: Boolean?`:** Preserves iOS `Thread.swift`'s tri-state root detection (`true`/`false`/`null` legacy unmarked) while providing `Post`/`PostThread` helpers.
- **Dependency-free common Kotlin grapheme scanner in `PostShareFormatter`:** Handles surrogate pairs, combining marks (Arabic harakat), variation selectors, skin-tone modifiers, ZWJ chains, regional-indicator pairs, and CRLF across all targets.
- **Separated `RelativeTime.full()` (Arabic plural categories 0/1/2/3–10/11–99/100+) from `RelativeTime.timestamp()`:** Cleanly serves both relative phrasing and `ThreadDetailView` absolute timestamps using `kotlin.time.Instant` + `kotlinx-datetime`.
- **Non-suspending `DefaultAppEvents`:** Backed by `MutableSharedFlow(replay = 0, extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)`.

### PR #9 — `module/shell-ios-framework-exports` (`shell`, open)
*composeApp: export :platform in ComposeApp iOS framework and link Apple frameworks*
- **Promote `projects.domain`, `projects.platform`, and `projects.presentation` to `api` in `composeApp/build.gradle.kts`:** Required by Kotlin/Native `framework { export(...) }` so Swift hosts (`AppDelegate`, `StoreKitBridge`, `iOSApp`) can import `:platform` via `ComposeApp`, paired with linker flags for 11 Apple frameworks.

### PR #10 — `module/core-data-endpoints-contracts` (`core-data`, open)
*core-data: v3 endpoint parity, Status/Subscriptions/DM contracts, remove stale 501 TODOs*
- **Dual catalog search (`search` + `searchCatalog`):** Keeps existing `MediaCatalog.search` returning `List<PostContent>` for legacy `CatalogSheet.kt` while exposing typed `searchCatalog(kind, query): AppResult<List<CatalogItem>, AppError>`.
- **Source-compatible additive contracts:** Every new repository method and data-class property carries a default so existing `:presentation` test fakes remain green.
- **Decoupled `StatusRepositoryImpl.markInboxAnswered()` from `unreadMessages`:** Only decrements `pendingInbox`, fixing iOS bug #9.
- **Anonymous `sendQuestion` omits `media_upload_id`:** Sends `media_url` + `media_type` to match iOS `MessagesAPI.send` and backend ownership checks.

---

## 3. Pending PRs Log

*(Future PRs #11+ will be appended here as they open and merge.)*
