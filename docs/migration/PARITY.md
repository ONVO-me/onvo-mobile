# ONVO Mobile — iOS → KMP Parity Checklist

Tracks 1:1 migration of all **133 Swift files** under `ONVO-me/onvo@4f94027a:apps/ios/Sources/` (Appendix A.1–A.4), supporting non-Swift files (Appendix A.5), and all **29 iOS bugs** remediated during conversion (§2.9).

**Final Status Snapshot (`main@b20f1f1` — Live Production Dual-Runner Visual & Functional Parity):**
- **133 / 133** Swift files mapped, verified against live production `ONVO-me/onvo` `main` (`apps/ios`), and **on `main`** (`0` pending, `0` open PRs; 82 dead legacy `apps/android` files ~10k LOC purged).
- **29 / 29** §2.9 iOS bugs fixed and **on `main`**.
- **Dual-Runner Live E2E Verified Green (`ubuntu-24.04`, `DemoMode` OFF, real backend `https://api.onvo.me/v3`, identical QA account):**
  - `CI`: [`51307420477`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51307420477) (`success`, all 7 modules + JVM tests + `ios-klib` compile).
  - `KMP iOS (x86sim)`: [`51307420386`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51307420386) (`success`, **42/42 live screenshots**, 0 crashes, Arabic RTL `rtl_order=True`, `onvo://u/...` deep link verified).
  - `Swift Ref (x86sim, untouched ONVO-me/onvo main apps/ios)`: [`51251729177`](https://github.com/Apdelrahman1911/onvo-apple-inputs-staging/actions/runs/51251729177), [`51301778776`](https://github.com/Apdelrahman1911/onvo-apple-inputs-staging/actions/runs/51301778776), [`51312317335`](https://github.com/Apdelrahman1911/onvo-apple-inputs-staging/actions/runs/51312317335) (`success`, 0 crashes).
  - `KMP Android (API 35 KVM)`: [`51242069421`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51242069421) (`success`, 42 live screenshots).
- **42 / 42 Paired Side-by-Side Live iOS Screens** (`avg SSIM = 0.6852`, `avg NRMSE = 0.1727` across dynamic live feeds; **`0.90–0.99`** on Auth, Forgot Password, Composer, Thread Detail, Sent Inbox, and Filtered Notifications; **`0.70–0.88`** on Timeline, Discover, Inbox, DMs, Notifications, Self Profile, Followers, Edit Profile, Settings, Account, Blocked Words, Share Cards, and Arabic RTL Profile).
- **Approved Design Exception:** `Account` (`34-settings-account`) and `Blocked words` (`36-settings-blocked-words`) intentionally remain full-screen pushed screens rather than modal sheets while matching `Swift Ref`'s inner typography, capsule controls, colors, and grouped card geometry (`0.80` / `0.84` SSIM).
- **100% iOS i18n parity:** `missing_en=0`, `missing_ar=0`, `diff_en=0`, `diff_ar=0` against `apps/ios/Sources/Resources/Localization/{en,ar}.json`.

**Status Legend:**
- `[x] Merged (PR #N)` — Landed on `main`
- `[-] Retired / Replaced` — Intentionally replaced by KMP stdlib/Ktor/Koin or dead code deleted

---

## A.1 `App/` (4), `Config/` (1), `Demo/` (1), `Localization/` (2) — 8 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | PR / Notes |
|---|---|---|---|---|
| `[x]` | `App/OnvoApp.swift` | `composeApp/.../App.kt` + `iosApp/iOSApp.swift` | `shell` / `platform-ios` | PR #9, #25, #30 + **MERGED PR #39, #40** |
| `[x]` | `App/RootView.swift` | `composeApp/.../App.kt` (`LaunchView` + `OnvoLocaleProvider`) | `shell` | PR #5, #30 (reactive locale switching, no tree rebuild) |
| `[x]` | `App/AppModel.swift` | `:domain` `StatusRepository`/`AppEvents` + `:shell` `DeepLinkCoordinator` | `core-data` / `shell` | PR #8, #10, #30 |
| `[x]` | `App/PushNotifications.swift` | `:platform/iosMain` `IosPush.kt` + `iosApp/AppDelegate.swift` + `:domain` `DeepLinkParser` | `platform-ios` / `core-data` | PR #8, #25, #30 (cold-start safe, ATT 500 ms chain) |
| `[x]` | `Config/OnvoConfig.swift` | `:data/.../config/BackendConfig.kt` + `iosApp/Info.plist` | `core-data` / `platform-ios` | PR #10, #25 (`ONVO_API_BASE_URL`, `ONVO_FB_APP_ID`, `SCSDK_CLIENT_ID`) |
| `[x]` | `Demo/DemoMode.swift` | `:data/.../demo/{DemoModeEngine,DemoFixtures}.kt` | `core-data` | PR #35 (Ktor `MockEngine`, fixes Bug #3 `sender_id`) |
| `[x]` | `Localization/L.swift` | `:ui/.../common/I18n.kt` (`tr()`, `trNow()`, `OnvoStrings`) | `design-system` | PR #5 (flat `{var}` JSON in `:ui`, instant EN/AR switch) |
| `[x]` | `Localization/LSeed.swift` | Merged into `ui/.../composeResources/files/i18n/{en,ar}.json` | `design-system` | PR #5 (1,110 keys: 687 `main` + 18 `LSeed` + 35 feature + 370 `mainsa`; Bug #4) |

---

## A.2 `Core/` — Auth (7), Extensions (1), Models (11), Networking (18), Util (7) — 44 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | PR / Notes |
|---|---|---|---|---|
| `[x]` | `Core/Auth/AppleSignIn.swift` | `:platform/iosMain` `IosAuth.kt` + Swift bridge | `platform-ios` | PR #25 (SHA-256 `nonce`, Bug #21) |
| `[x]` | `Core/Auth/AuthAPI.swift` | `:data/.../auth/AuthRepositoryImpl.kt` | `core-data` | PR #10, #27 |
| `[x]` | `Core/Auth/AuthModels.swift` | `:domain` `AppStatus`/`WebModal`/`AppDialog` + `:data` `AuthDtos.kt` | `core-data` | PR #10 |
| `[x]` | `Core/Auth/Authenticator.swift` | `:data/.../http/ApiClient.kt` (`OnvoAuthPlugin`) | `core-data` | PR #27 (proactive `accessExpiry`, anon mint, single-flight refresh; Bug #28) |
| `[x]` | `Core/Auth/OAuthAttempt.swift` | `:data/.../auth/OAuthAttempt.kt` + `commonTest` | `core-data` | PR #31 (UUID `nonce`, strict callback & `error` validation) |
| `[x]` | `Core/Auth/OAuthWebSession.swift` | `:platform/iosMain` `IosWebOAuthLauncher` | `platform-ios` | PR #25 (`ASWebAuthenticationSession`, `ephemeral = false`) |
| `[x]` | `Core/Auth/TokenStore.swift` | `:platform/iosMain` `IosKeychainStorage` + `LegacyIosSessionMigrator` | `platform-ios` | PR #25 (`SecItem*`, migrates `me.onvo.app.tokens` → `me.onvo.secure`) |
| `[x]` | `Core/Extensions/Collections.swift` | `:core` `CollectionExt.kt` (`appendDeduplicated`) | `core-data` | PR #31 |
| `[x]` | `Core/Models/Author.swift` | `:domain` `User` / `Author` | `core-data` | PR #10 |
| `[x]` | `Core/Models/Catalog.swift` | `:domain` `CatalogItem` / `CatalogKind` | `core-data` | PR #10 (`Movie`, `Television`, `Song`) |
| `[x]` | `Core/Models/Category.swift` | `:domain` `PostCategory` (12 cases, 6 `featured`) | `core-data` | Baseline + PR #10 |
| `[x]` | `Core/Models/Conversation.swift` | `:domain` `DirectConversation` / `DmMediaAttachment` | `core-data` | PR #10 (`media_type`/`media_url`/`media`, `peerIsVerified`) |
| `[x]` | `Core/Models/Message.swift` | `:domain/.../messaging/Message.kt` | `core-data` | PR #10 (`SenderHint`, `SentStatus`, `Question`/`Quote`) |
| `[x]` | `Core/Models/Notification.swift` | `:domain` `AppNotification` + `:data` mapper | `core-data` | PR #8, #10 (Bug #19 `"bookmark"`, 3-actor grouping, preview suppression) |
| `[x]` | `Core/Models/Preferences.swift` | `:domain` + `:data` `@SerialName` DTOs | `core-data` | PR #10 (`Safety`, `Inbox`, `Notifications` incl. `notifyNewLike`) |
| `[x]` | `Core/Models/Profile.swift` | `:domain` `Profile`, `SocialLinkInput`, `Account` | `core-data` | PR #10 (16 links w/ `title`, `plusActive`, `country`, `gender`) |
| `[x]` | `Core/Models/SettingsModels.swift` | `:domain` `SettingsInfo`, `OgPrefs`, `SenderRegion`, `DeviceSession`, `BlockedRow`, `PlusStatus`, `DailySchedule` | `core-data` | PR #10 (`lat`/`lng`/`precise`, `ipAddress`, guest `vuse`) |
| `[x]` | `Core/Models/Story.swift` | `:domain` `Story`, `StoryViewer`, `StoryComment` | `core-data` | PR #10 (`createdAt`, `username`, `isLiked`, `nextCursor`) |
| `[x]` | `Core/Models/Thread.swift` | `:domain/.../thread/ThreadAdapter.kt` | `core-data` | PR #8 (tri-state root + iterative cycle-safe DFS depth-2 cap) |
| `[x]` | `Core/Networking/APIClient.swift` | `:data/.../http/ApiClient.kt` | `core-data` | Baseline + PR #27 |
| `[x]` | `Core/Networking/APIEnvelope.swift` | `:data/.../http/ApiEnvelope.kt` | `core-data` | Baseline + PR #10 |
| `[x]` | `Core/Networking/APIError.swift` | `:core` `AppError` + `:data` error mapper | `core-data` | PR #10 (`NoCredentials`, `OAuthOnly`, `InvalidCredentials`, `OAuthFailed`) |
| `[x]` | `Core/Networking/APIResponses.swift` | `:data/.../http/ApiResponses.kt` | `core-data` | Baseline + PR #10 |
| `[-]` | `Core/Networking/AnyEncodable.swift` | Replaced by `kotlinx.serialization` `JsonObject` | `core-data` | Not needed in Kotlin |
| `[x]` | `Core/Networking/Endpoint.swift` | `:data/.../config/BackendConfig.kt` (`ApiV3`) | `core-data` | PR #10, #27 |
| `[x]` | `Core/Networking/EngageAPI.swift` | `:data/.../repository/RealRepositories.kt` | `core-data` | PR #10 |
| `[-]` | `Core/Networking/HTTPMethod.swift` | Replaced by Ktor `io.ktor.http.HttpMethod` | `core-data` | Built-in to Ktor |
| `[x]` | `Core/Networking/MessagesAPI.swift` | `:data/.../repository/RealRepositories.kt` | `core-data` | PR #10 |
| `[x]` | `Core/Networking/NotificationsAPI.swift` | `:data/.../repository/` (`Notifications`, `DMs`, `Devices`, `Subscriptions`) | `core-data` | PR #10 (`dms/unread/count`, `subscriptions/apple`, `portal`) |
| `[-]` | `Core/Networking/OnvoAPI.swift` | Replaced by Koin repository injection | `core-data` | 15 namespaces mapped to domain repos |
| `[x]` | `Core/Networking/PostsAPI.swift` | `:data/.../repository/FeedRepositoryImpl.kt` + `MediaCatalog` | `core-data` | PR #10 (`fetchExplore`, `searchCatalog`, etc.) |
| `[x]` | `Core/Networking/ResponseCache.swift` | `:data/.../cache/ResponseCache.kt` | `core-data` | PR #27 (6 MiB LRU, 14-day TTL, FIPS 180-4 SHA-256 scope) |
| `[x]` | `Core/Networking/SettingsAPI.swift` | `:data/.../repository/RealRepositories.kt` + `AccountControlsImpl.kt` | `core-data` | PR #10 |
| `[x]` | `Core/Networking/StoriesAPI.swift` | `:data/.../repository/RealRepositories.kt` + `StoryDiscussionImpl.kt` | `core-data` | PR #10 |
| `[x]` | `Core/Networking/TimelineAPI.swift` | `:data/.../repository/FeedRepositoryImpl.kt` | `core-data` | PR #10 (`feed/home`, `seen`, `events`) |
| `[x]` | `Core/Networking/UploadsAPI.swift` | `:data/.../repository/MediaRepositoryImpl.kt` | `core-data` | **MERGED PR #6** (`uploads/permit` + 202 `uploads/status/{id}`) |
| `[x]` | `Core/Networking/UsersAPI.swift` | `:data/.../repository/UserRepositoryImpl.kt` | `core-data` | PR #10 |
| `[-]` | `Core/Util/AnyCodable.swift` | Replaced by `kotlinx.serialization.json.JsonElement` | `core-data` | Built-in to `kotlinx.serialization` |
| `[x]` | `Core/Util/DecodingHelpers.swift` | `:data/.../http/FlexibleIdSerializer.kt` | `core-data` | Baseline + PR #10 |
| `[x]` | `Core/Util/DeviceInfo.swift` | `:platform` `PlatformInfo` (`IosPlatform.kt`) | `platform-ios` | PR #25 |
| `[x]` | `Core/Util/MediaUploader.swift` | `:data` `MediaUploader` + `:platform` `ImageResizer` | `core-data` / `platform-ios` | **MERGED PR #6** + PR #25 (`ImageResizer`; Bug #1) |
| `[x]` | `Core/Util/RelativeTime.swift` | `:core/.../time/RelativeTime.kt` | `core-data` | PR #8 (localized EN + AR `short()`, `full()`, `timestamp()`; Bug #29) |
| `[x]` | `Core/Util/TextDirection.swift` | `:ui/.../common/Rtl.kt` (`isRtlText`, `autoDirection`) | `design-system` | PR #5 |
| `[x]` | `Core/Util/ThreadCache.swift` | `:data/.../cache/ThreadCache.kt` | `core-data` | PR #27 (FIFO 80, cleared on logout & relationship changes) |

---

## A.3 `DesignSystem/` — Components (13), Glass (2), Theme (4) — 19 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | PR / Notes |
|---|---|---|---|---|
| `[x]` | `DesignSystem/Components/Avatar.swift` | `:ui/.../common/Avatar.kt` | `design-system` | PR #18 (`fallbackUrl` retry + guest glyph) |
| `[x]` | `DesignSystem/Components/CachedAsyncImage.swift` | `:ui/.../image/OnvoImageLoader.kt` + `OnvoAsyncImage.kt` | `design-system` | PR #5 (Coil 3: 64 MB mem / 256 MB disk) |
| `[-]` | `DesignSystem/Components/ComingSoonView.swift` | Deleted | `design-system` | Dead code (0 callers) |
| `[x]` | `DesignSystem/Components/EmptyArt.swift` | `:ui/.../common/EmptyArt.kt` | `design-system` | PR #18 (11 Compose `Canvas` vector arts) |
| `[x]` | `DesignSystem/Components/EmptyStateView.swift` | `:ui/.../common/EmptyStateView.kt` | `design-system` | PR #18 (`EmptyStateView` + `ErrorStateView`) |
| `[x]` | `DesignSystem/Components/ImageCropper.swift` | `:ui/.../common/ImageCropper.kt` | `design-system` | PR #18 (1–5× zoom, 4:5/9:16/1:1 + JPEG/PNG codecs) |
| `[x]` | `DesignSystem/Components/MediaEmbed.swift` | `:ui/.../common/MediaEmbed.kt` + `VideoPlayerSurface.kt` | `design-system` | PR #18 (`CatalogLabel`, `QuotedPostCard`, pooled video; Bug #8) |
| `[x]` | `DesignSystem/Components/MediaPickerField.swift` | `:platform` `ImagePicker` + `:ui/.../compose` | `platform-ios` / `feature-feed` | PR #20, #25 (images-only w/ localized video rejection; Bug #2) |
| `[x]` | `DesignSystem/Components/OnvoBackdrop.swift` | `:ui/.../common/OnvoBackdrop.kt` | `design-system` | PR #18 |
| `[x]` | `DesignSystem/Components/Skeleton.swift` | `:ui/.../common/Skeleton.kt` | `design-system` | PR #18 (`skeleton()`, `SkeletonThreadCard`, `StoriesSkeleton`) |
| `[x]` | `DesignSystem/Components/SocialBrand.swift` | `:ui/.../common/SocialBrand.kt` | `design-system` | PR #18 (16 brands; `social_an.png` resized 128 px; Bug #5) |
| `[x]` | `DesignSystem/Components/Toast.swift` | `:ui/.../common/ToastHost.kt` | `design-system` | PR #5, #36 (snackbar + Nativra `AdaptiveAlertDialog`) |
| `[x]` | `DesignSystem/Components/UserRow.swift` | `:ui/.../common/UserRow.kt` + `VerifiedBadge.kt` | `design-system` | PR #18 |
| `[x]` | `DesignSystem/Glass/GlassControls.swift` | `:ui/.../theme/GlassControls.kt` | `design-system` | PR #5, #36 (Nativra iOS 26 Liquid Glass `AdaptiveButton`/`AdaptiveIconButton`) |
| `[x]` | `DesignSystem/Glass/GlassKit.swift` | `:ui/.../theme/GlassKit.kt` + `NativeLiquidGlassSupport.*.kt` | `design-system` | PR #5, #36 |
| `[x]` | `DesignSystem/Theme/AppSettings.swift` | `:platform` `LegacyIosSessionMigrator` + `:data` `LanguageRepositoryImpl` | `platform-ios` / `core-data` | PR #25 (migrates `onvo_theme`/`onvo_lang` → `theme`/`lang`) |
| `[x]` | `DesignSystem/Theme/OnvoColor.swift` | `:ui/.../theme/OnvoColor.kt` | `design-system` | PR #5 |
| `[x]` | `DesignSystem/Theme/OnvoLayout.swift` | `:ui/.../theme/{OnvoSpacing,OnvoRadius,OnvoFont}.kt` | `design-system` | PR #5, #18 (canonical `IBM Plex Sans Arabic` + `Inter` fonts) |
| `[x]` | `DesignSystem/Theme/OnvoSurface.swift` | `:ui/.../theme/OnvoSurface.kt` | `design-system` | PR #5 |

---

## A.4 `Features/` — 62 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | PR / Notes |
|---|---|---|---|---|
| `[x]` | `Features/Auth/AuthView.swift` | `:ui/.../feature/auth/AuthRoot.kt` + `AuthViewModel` | `shell` | PR #12, #41 (compact spacing) |
| `[x]` | `Features/Auth/ForgotPasswordSheet.swift` | `:ui/.../feature/auth/ForgotPasswordRoot.kt` | `shell` | PR #12, #41 (compact spacing) |
| `[x]` | `Features/Common/FollowableUserRow.swift` | `:ui/.../feature/social/FollowableUserRow.kt` | `feature-feed` | PR #13 (+ `SuggestedCarousel`) |
| `[x]` | `Features/Common/PeopleListSheet.swift` | `:ui/.../feature/social/PeopleListSheet.kt` | `feature-feed` | PR #13 |
| `[x]` | `Features/Common/PostShare.swift` | `:domain/.../share/PostShareFormatter.kt` | `core-data` | PR #8 |
| `[x]` | `Features/Common/ReportSheet.swift` | `:ui/.../feature/social/ReportSheet.kt` | `feature-feed` | PR #13 |
| `[x]` | `Features/Common/SafariView.swift` | `:platform` `InAppBrowser` (`SFSafariVC` / Custom Tabs) | `platform-ios` | PR #25 |
| `[x]` | `Features/Common/ShareSheet.swift` | `:ui/.../feature/share/ShareSheet.kt` | `share-cards` | PR #14 (RFC 3986 Bug #6, RTL chevron Bug #25, Coil cache) |
| `[x]` | `Features/Common/ThreadEngaging.swift` | `:domain` `PostInteractionStore` + `:presentation` | `core-data` / `feature-feed` | PR #3, #22, #24 |
| `[x]` | `Features/Common/ThreadListModel.swift` | `:presentation/.../home/ThreadListViewModel.kt` + `:ui` `ThreadFeed` | `feature-feed` | PR #3, #24 |
| `[x]` | `Features/Common/WebAdModal.swift` | `:ui/.../navigation/WebAdModal.kt` + `ServerPromptHost.kt` | `shell` | PR #30 (`nativra-webview`, `window.onvo.*` JS bridge, countdown) |
| `[x]` | `Features/Compose/CatalogButton.swift` | `:ui/.../feature/compose/CatalogSheet.kt` | `feature-feed` | PR #20 (350 ms debounce, ≥2 chars) |
| `[x]` | `Features/Compose/Composers.swift` | `:ui/.../feature/compose/*` (6 consolidated composers) | `feature-feed` | PR #20 (Edit title Bug #15, `ComposerLimits` Bug #28) |
| `[x]` | `Features/DMs/DMConversationsView.swift` | `:ui/.../feature/dms/DirectMessagesRoot.kt` | `feature-messaging` | PR #11 (`DirectMessagesUnreadStore` Bug #9) |
| `[x]` | `Features/DMs/DMThreadView.swift` | `:ui/.../feature/dms/DirectThreadRoot.kt` | `feature-messaging` | PR #11 (auto-BiDi, 5,000-char cap, media DMs, iOS profile button) |
| `[x]` | `Features/Discover/DiscoverView.swift` | `:ui/.../feature/search/SearchRoot.kt` (`DiscoverRoot`) + `CategoryFeedRoot.kt` | `feature-feed` | PR #13, #33 (280 ms debounce, real error state) |
| `[x]` | `Features/Inbox/BookmarksView.swift` | `:ui/.../feature/home/BookmarksRoot.kt` | `feature-feed` | PR #24 |
| `[x]` | `Features/Inbox/InboxView.swift` | `:ui/.../feature/messages/InboxRoot.kt` | `feature-messaging` | PR #32, #43 (dark-mode tab contrast + swipe guard; Bug #10) |
| `[x]` | `Features/Inbox/SenderInfoSheet.swift` | `:ui/.../feature/messages/SenderInfoSheet.kt` | `feature-messaging` | PR #32 (errors surfaced + `lat`/`lng`/`precise` Bug #27) |
| `[x]` | `Features/Notifications/NotificationsView.swift` | `:ui/.../feature/notifications/NotificationsRoot.kt` | `feature-messaging` | PR #28, #43 (no swipe bleed; Bug #19, 3-avatar group) |
| `[x]` | `Features/Profile/AvatarViewer.swift` | `:ui/.../feature/media/AvatarViewer.kt` | `feature-profile-stories` | PR #16 (unified `pointerInput` pinch + drag-dismiss) |
| `[x]` | `Features/Profile/FollowList.swift` | `:ui/.../feature/profile/ProfilePeopleRoot.kt` (`FollowList`) | `feature-profile-stories` | PR #16 (followers/following + own Remove confirm) |
| `[x]` | `Features/Profile/OnvoLinkView.swift` | `:ui/.../feature/qr/OnvoLinkRoot.kt` | `feature-profile-stories` | PR #16 (`rememberQrCodePainter` Bug #24, localized self-test Bug #25) |
| `[x]` | `Features/Profile/ProfileModel.swift` | `:presentation/.../profile/ProfileViewModel.kt` | `feature-profile-stories` | PR #16 (generation guard, PR #7 pagination fix, own-stories filter) |
| `[x]` | `Features/Profile/ProfileView.swift` | `:ui/.../feature/profile/ProfileRoot.kt` | `feature-profile-stories` | PR #16, #44 (`isSelf` fix; neutral header, 82 dp avatar, 16 links) |
| `[x]` | `Features/Settings/EditFieldView.swift` | `:ui/.../feature/settings/EditFieldRoot.kt` | `feature-settings` | PR #7, #34 (300 ms debounced username check) |
| `[x]` | `Features/Settings/OGLinkCardEditor.swift` | `:ui/.../feature/settings/OgLinkCardRoot.kt` | `feature-settings` | PR #7, #34 (wired under Plus, P3 hex clamping Bug #26) |
| `[x]` | `Features/Settings/PremiumView.swift` | `:ui/.../feature/premium/PremiumRoot.kt` | `feature-settings` | PR #7, #34 (Annual pre-select, **Keep Restore D-003**, Stripe portal) |
| `[x]` | `Features/Settings/SafetyDetailViews.swift` | `:ui/.../feature/settings/SafetySubRoots.kt` | `feature-settings` | PR #7, #34 (blocked words + blocked accounts incl. guest `vuse`) |
| `[x]` | `Features/Settings/SettingsDetailViews.swift` | `:ui/.../feature/settings/SettingsSubRoots.kt` | `feature-settings` | PR #7, #34 (`gender` Bug #12, `linkKeys` Bug #13, password, sessions) |
| `[x]` | `Features/Settings/SettingsModel.swift` | `:presentation/.../settings/SettingsViewModel.kt` | `feature-settings` | PR #7, #34 |
| `[x]` | `Features/Settings/SettingsView.swift` | `:ui/.../feature/settings/SettingsRoot.kt` | `feature-settings` | PR #7, #34 (10 rows + Sign Out, no initial POST Bug #11, local-TZ Bug #14) |
| `[x]` | `Features/Settings/StoreKitManager.swift` | `:platform/iosMain` `IosBillingManager` + `iosApp/StoreKitBridge.swift` | `platform-ios` | PR #25 (app-scoped singleton, `Transaction.updates`, `appAccountToken` Bug #20) |
| `[x]` | `Features/Share/Cards/ShareCardTemplate.swift` | `:ui/.../feature/share/ShareCardTemplate.kt` | `share-cards` | PR #14 (12 templates; `.country` queued for follow-up PR) |
| `[x]` | `Features/Share/Cards/ShareCardData.swift` | `:ui/.../feature/share/ShareCardData.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/ShareCardChrome.swift` | `:ui/.../feature/share/ShareCardChrome.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/ShareCardRenderer.swift` | `:ui/.../feature/share/ShareCardRenderer.kt` | `share-cards` | PR #14 (`1080×1920` PNG + LRU cache + IG/Snap/Photos) |
| `[x]` | `Features/Share/Cards/NoirCard.swift` | `:ui/.../feature/share/cards/NoirCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/MonoCard.swift` | `:ui/.../feature/share/cards/MonoCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/ContainerCard.swift` | `:ui/.../feature/share/cards/ContainerCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/AuroraCard.swift` | `:ui/.../feature/share/cards/AuroraCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/SunsetCard.swift` | `:ui/.../feature/share/cards/SunsetCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/MinimalCard.swift` | `:ui/.../feature/share/cards/MinimalCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/FrostCard.swift` | `:ui/.../feature/share/cards/FrostCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/RetroCard.swift` | `:ui/.../feature/share/cards/RetroCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/BubbleCard.swift` | `:ui/.../feature/share/cards/BubbleCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/MidnightCard.swift` | `:ui/.../feature/share/cards/MidnightCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/SpotlightCard.swift` | `:ui/.../feature/share/cards/SpotlightCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Share/Cards/OceanCard.swift` | `:ui/.../feature/share/cards/OceanCard.kt` | `share-cards` | PR #14 |
| `[x]` | `Features/Shell/AppShell.swift` | `:ui/.../navigation/OnvoShell.kt` + `PlatformTabBarOverlay.*.kt` | `shell` | PR #30 (5-tab Nativra `AdaptiveNavigationBar` + iOS badges/avatar overlay) |
| `[x]` | `Features/Shell/AppearanceSheet.swift` | `:ui/.../navigation/AppearanceSheet.kt` | `shell` | PR #30 |
| `[x]` | `Features/Shell/NavigationDestinations.swift` | `:ui/.../navigation/{Routes,TopLevelBackStack}.kt` | `shell` | **MERGED PR #4** + PR #30, #39 |
| `[x]` | `Features/Shell/Route.swift` | `:ui/.../navigation/Routes.kt` | `shell` | **MERGED PR #4** (`@Serializable OnvoRoute`, edge swipe-back) |
| `[x]` | `Features/Shell/VerifyEmailBanner.swift` | `:ui/.../navigation/VerifyEmailBanner.kt` | `shell` | PR #30 (per-`userId` dismiss Bug #7) |
| `[x]` | `Features/Stories/StoriesRow.swift` | `:presentation` `StoriesViewModel` + `:ui/.../stories/StoriesRow.kt` | `feature-profile-stories` | PR #15, #44 (`StatusRepository` self sync; Bug #17) |
| `[x]` | `Features/Stories/StoryDeepLinkView.swift` | `:ui/.../stories/StoryDeepLinkRoot.kt` | `feature-profile-stories` | PR #15 (404 error UI Bug #18) |
| `[x]` | `Features/Stories/StorySheets.swift` | `:ui/.../stories/StorySheets.kt` | `feature-profile-stories` | PR #15 (full i18n Bug #25, 9:16 crop + codec) |
| `[x]` | `Features/Stories/StoryViewerScreen.swift` | `:ui/.../stories/StoryViewerScreen.kt` | `feature-profile-stories` | PR #15 (all 5 Bug #16 fixes) |
| `[x]` | `Features/Timeline/ThreadCard.swift` | `:ui/.../feature/home/ThreadCard.kt` + `PostActions.kt` | `feature-feed` | PR #24 (unified menu + confirms Bug #23) |
| `[x]` | `Features/Timeline/ThreadDetailView.swift` | `:presentation` + `:ui/.../feature/home/detail/ThreadDetailRoot.kt` | `feature-feed` | PR #22, #45 (`Refreshable` `fillMaxWidth`; Bug #23) |
| `[x]` | `Features/Timeline/TimelineModel.swift` | `:presentation/.../home/HomeViewModel.kt` | `feature-feed` | PR #3 (Explore fallback, `SeenBatcher`, retryable paging Bug #22) |
| `[x]` | `Features/Timeline/TimelineView.swift` | `:ui/.../feature/home/TimelineRoot.kt` | `feature-feed` | PR #24, #45 (`Refreshable` `fillMaxWidth` + Appearance `contentDescription`) |

*(Total Swift files: 8 + 44 + 19 + 62 = **133 / 133**.)*

---

## A.5 Non-Swift Assets, Configs, Tests & Tooling

| Status | Source Path (`apps/ios`) | Target Destination / Disposition | Owner / PR |
|---|---|---|---|
| `[x]` | `project.yml`, `Info.plist`, `Onvo.entitlements` | `xtool.yml` (**MERGED PR #19**) + `iosApp/iosApp/{Info.plist,iosApp.entitlements}` (PR #25; NO committed `GoogleService-Info.plist`) | `ci` / `platform-ios` |
| `[x]` | `Onvo.storekit` | `iosApp/Onvo.storekit` (reconciled ASC group `21708846`) | `platform-ios` (PR #25) |
| `[x]` | `Resources/Localization/{en,ar}.json` | `ui/src/commonMain/composeResources/files/i18n/{en,ar}.json` (1,110 keys, 100% EN/AR parity) | `design-system` (PR #5) |
| `[x]` | `Resources/Assets.xcassets` (21 entries) | `AppIcon`, `OnvoWordmark`, `GoogleLogo`, `XLogo` (PR #5), 16 resized `social_*` icons (PR #18); `OnvoMark` deleted | `design-system` / `platform-ios` |
| `[x]` | `Tests/ThreadNavigationTests.swift` | `:domain/commonTest` (PR #8) + `:data/commonTest` (PR #31) | `core-data` |
| `[-]` | `_backup/media/` (5 files) | Retired (superseded by `Catalog`; RN legacy pruned in PR #21) | `foundation` |
| `[-]` | `AppStore/` | Marketing assets only (not shipped in client repo) | — |

---

## §2.9 iOS Bug Remediation Tracker (29 / 29)

| # | Bug Summary | Owner | Status |
|---|---|---|---|
| 1 | `MediaUploader` downscales in points instead of pixels (512/1440/1280 px) | `core-data` / `platform-ios` | `[x]` PR #6 + `[x]` PR #25 |
| 2 | `MediaPickerField` offers `.videos` then silently drops video | `feature-feed` / `platform-ios` | `[x]` PR #20, #25 |
| 3 | `DemoFixtures.dmThread` omits `sender_id` | `core-data` | `[x]` PR #35 |
| 4 | 18 `LSeed.swift` keys missing from `en.json`/`ar.json` | `design-system` | `[x]` PR #5 |
| 5 | `social_an.png` is 8333×8196 px (767 KB) | `design-system` | `[x]` PR #18 (128 px / 7 KB) |
| 6 | `shareEnc` uses `.urlQueryAllowed` (fails on `&`, `=`, `+`, `#`) | `share-cards` | `[x]` PR #14 |
| 7 | `VerifyEmailBanner` dismiss never resets across accounts | `shell` | `[x]` PR #30 |
| 8 | `MediaEmbed` creates `AVPlayer` inside `body` | `design-system` / `platform-ios` | `[x]` PR #18 |
| 9 | DM unread counter coupled to `markInboxAnswered()`; `dms/unread/count` unused | `core-data` / `feature-messaging` | `[x]` PR #10, #11 |
| 10 | Inbox `markSeen` flushes only at ≥5 with no dispose flush | `feature-messaging` | `[x]` PR #32 |
| 11 | `PrefToggleList` fires spurious POST on hydrate | `feature-settings` | `[x]` PR #7, #34 |
| 12 | `AccountView` `gender` compares against stale `vm.info` | `feature-settings` | `[x]` PR #7, #34 |
| 13 | `EditProfileView.linkKeys` ignores `title` | `feature-settings` | `[x]` PR #7, #34 |
| 14 | `ScheduleView` hardcoded to UTC | `feature-settings` | `[x]` PR #7, #34 |
| 15 | `EditMessageSheet` title uses `settings.profileForm.save` | `feature-feed` | `[x]` PR #20 |
| 16 | `StoryViewerScreen`: missing captions, edit sync, share URL, background pause, timer drift | `feature-profile-stories` | `[x]` PR #15 |
| 17 | `StoriesRow` hides `+` when user has active story | `feature-profile-stories` | `[x]` PR #15 |
| 18 | `StoryDeepLinkView` silently dismisses on 404 | `feature-profile-stories` | `[x]` PR #15 |
| 19 | `Notification.swift` drops `"bookmark"` in-app | `core-data` / `feature-messaging` | `[x]` PR #4 + `[x]` PR #8, #10, #28 |
| 20 | `StoreKitManager` view-scoped; non-`UInt64` user ID silent fail | `platform-ios` | `[x]` PR #25 |
| 21 | `AppleSignIn` missing SHA-256 nonce | `platform-ios` | `[x]` PR #25 |
| 22 | `TimelineModel` permanently stops paging on transient error; `flushedSeen` never resets; error message dropped | `feature-feed` | `[x]` PR #3, #24 |
| 23 | `ThreadCard` edit/quote don't refresh; block lacks confirm; `ThreadDetail` menu drifts | `feature-feed` | `[x]` PR #22, #24 |
| 24 | `OnvoLinkView` recreates `CIContext` per render; self-test locks disabled on error | `feature-profile-stories` | `[x]` PR #16 |
| 25 | `ShareSheet` non-mirroring chevron; hardcoded English in Stories & OnvoLink | `share-cards` / `feature-profile-stories` | `[x]` PR #14, #15, #16 |
| 26 | `OGLinkCardEditor` orphaned; P3 color hex clamping | `feature-settings` | `[x]` PR #7, #34 |
| 27 | `SenderInfoSheet` ignores `lat`/`lng`/`precise` & swallows errors | `core-data` / `feature-messaging` | `[x]` PR #10, #32 |
| 28 | Zero composer char limits; offline bootstrap treated as signed-out; unused `accessExpiry`; logout skips FCM delete | `feature-feed` / `core-data` / `platform-ios` | `[x]` PR #20, #25, #27 |
| 29 | `RelativeTime.short()` is English-only | `core-data` | `[x]` PR #8 |

---

## Live 3-Runner Production Parity Verification (`DemoMode` OFF)

Verified live against production `https://api.onvo.me/v3` on `ubuntu-24.04` runners using the exact same dedicated QA primary (`onvo_qa_9052cd`) and peer (`onvo_peer_9052cd`) accounts across **3 independent runners**:

- **Runner A (`swift-ios-ref`):** Private `Apdelrahman1911/onvo-apple-inputs-staging` running 100% untouched production `ONVO-me/onvo` → `apps/ios/Sources/` (133 Swift files) via `darwinkit v1.1.10` + `xtool` + `x86sim` (`iPhone 17 Pro`) + `ui-test-actions v5.7.2` — **PASS 8/8 domains, 0 crashes** (`51251729177`, 36 screenshots on `c69bde9`; full RTL/Light reference `51171032852`).
- **Runner B (`kmp-ios`):** `ONVO-me/onvo-mobile` (`iosApp`) via `darwinkit v1.1.10` + `xtool` + `x86sim` (`iPhone 17 Pro`) + `ui-test-actions v5.7.2` — **PASS 8/8 domains, 0 crashes, `rtl_verified: true`**, 41 live screenshots on `c69bde9` (`51250439353`).
- **Runner C (`kmp-android`):** `ONVO-me/onvo-mobile` (`:composeApp`) via Android API 35 KVM + `ui-test-actions v5.7.2` — **PASS 8/8 domains, 0 crashes, `rtl_verified: true`**, 42 live screenshots (`51242069421`, `de8f417`, covering Light Mode, Dark Mode, Arabic RTL, compact `AuthRoot`, compact error dialog, and `Account` / `Blocked words` routing).
- **Light CI (`51250439287`, `c69bde9`):** **PASS** (Gradle wrapper, Android `assembleDebug`, Desktop compile + JVM tests including `V3ParityTest` & `NotificationsParseTest`, strict `ios-klib` gating across all 7 modules for `iosArm64` + `iosSimulatorArm64`).

### Side-by-Side Swift vs. KMP iOS Visual & Data Parity Metrics (`c69bde9`, 35 Paired Live Screens, Avg SSIM `0.7012`)
- **Auth & Error Alert:** `02-auth-invalid-error` (**SSIM 0.9853**), `01-auth-login` (**SSIM 0.9824**), `04-auth-signup-mode` (**SSIM 0.9328**), `03-auth-forgot-password` (**SSIM 0.8980**).
- **Timeline, Composer & Thread Detail:** `08-composer-sheet` (**SSIM 0.9397**), `14-bookmarks` (**SSIM 0.7484**), `05-timeline-authenticated` (**SSIM 0.7388**), `10-timeline-after-post` (**SSIM 0.7290**), and `11-thread-detail` (live root post `[ONVO-QA] text-post` + `1 Replies` + 5-icon bar + `1 replies` + `ONVO QA Peer` nested reply verified visually 1:1 on KMP iOS `51250439353` against Swift `51238661221`).
- **Stories, Share Sheet & Share Cards:** `16-story-replies-sheet` (**SSIM 0.8612**), `18-share-cards-noir` (**SSIM 0.8422**), `17-share-sheet` (**SSIM 0.7426**), `15-story-viewer` (**SSIM 0.7290**), `18-share-cards-studio` (**SSIM 0.5877**), with zero photo-permission crashes.
- **Discover, Inbox, Notifications & Profiles:** `24-inbox-sent` (**SSIM 0.9524**), `28-notifications-filtered` (**SSIM 0.8673**), `23-inbox-questions` (**SSIM 0.8424**), `25-dm-conversations` (**SSIM 0.7644**), `29-profile-self` (**SSIM 0.7638**), `27-notifications-all` (**SSIM 0.7361**, real post previews restored), `30-profile-followers` (**SSIM 0.7057**), `21-discover-category` (**SSIM 0.6188**), `19-discover-landing` (**SSIM 0.6227**, exact SF Symbols, chevrons, dark indigo tiles, hairline divider, compact `Follow` pills, and pitch-black `Diff x3` on floating `UITabBar`), `31-profile-peer` (**SSIM 0.6037**).
- **Settings, Safety, Blocked Words, `ONVO Plus` & Full Arabic RTL:** `36-settings-blocked-words` (**SSIM 0.8674**, user-approved full-screen presentation), `34-settings-account` (**SSIM 0.8229**, user-approved full-screen presentation), `33-settings-main` (**SSIM 0.7843**, bold large `"Settings"` title), `35-settings-safety` (**SSIM 0.6739**), `37-onvo-plus-paywall` (**SSIM 0.6026**, graceful StoreKit 2 without blocking simulator alert), and full Dark-Mode Arabic RTL mirroring (`43-rtl-timeline` through `51-rtl-settings`, `rtl_verified: true`, clean trailing RTL ellipses on Latin names & `@handles`, `VerifyEmailBanner` dismissed cleanly).

---

## ONVO 4.0 Live Cross-Platform Parity Verification (PR #47, `DemoMode` OFF)

Verified live against production `https://api.onvo.me/v3` on `ubuntu-24.04` runners on commit `230373a` (staggered runs sharing QA accounts `onvo_qa_9052cd` / `onvo_peer_9052cd`; note `onvo-apple-inputs-staging/swift-ref` remains on legacy v3.1.1 and read-only, so ONVO 4.0 visual parity is verified cross-platform between **KMP iOS** and **KMP Android**):

| Suite | Run | Result | Highlights |
|---|---|---|---|
| **Light CI** (`ci.yml`) | [`51969281755`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51969281755) | **PASS** | All 38 Gradle modules: wrapper, Android `assembleDebug`, Desktop compile + JVM tests, strict `ios-klib` (`iosArm64` + `iosSimulatorArm64`) |
| **KMP iOS Live E2E (`x86sim`)** (`ios-linux.yml`) | [`51970824736`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51970824736) | **PASS (8/8, 0 crashes)** | **40 live screenshots**, `rtl_verified: true`, `ONVO.app` (`4.0.0`, `minos 17.0.0`, `Assets.car`, Compose resources) |
| **KMP Android Live E2E (API 35 KVM)** (`android-e2e.yml`) | [`51969279209`](https://github.com/ONVO-me/onvo-mobile/actions/runs/51969279209) | **PASS (8/8, 0 crashes)** | **29 live screenshots**, `run_teardown=true`, `-gpu swangle_indirect -feature -Vulkan` |

### Visually Verified ONVO 4.0 Parity Matrix (KMP iOS vs. KMP Android)
- **Welcome & Auth (`01`–`03`, `06`, `53`):** Identical 9-card art wall, ONVO wordmark, Gellix display typography, Forgot Password, Invalid Password error, cold-restart session persistence (Keychain `me.onvo.secure` / EncryptedPrefs), and clean sign-out; iOS renders prominent full-width **Continue with Apple** directly below **Continue with email** and above `[Google] [X]` (Guideline 4.8).
- **Home, Thread Detail, Stories & My Link QR (`05`, `07`–`08`, `11`–`17`):** Identical For You / Following pills, live Arabic/English posts, story rings, Liquid Glass 5-tab bar (`Home | Games | Build | Inbox | You`) with live unread badges, Thread Detail live like toggle, Story Viewer, and `"Your ONVO link"` QR sheet.
- **Games Store, Rooms, Library & Build Studio (`19`–`22`):** Pixel-matched hero poster (`Quiz Party` / `زمان ومكان`, `Play now`, bookmark, share), `"Pick a game to start a room with friends"` (`Mosslight`, `Ants of Empire`), Rooms host UI, Library (`Saved games | Recently played`), and Build Studio (`Create | My games`, `"What will you build?"`, lemon-tinted prompt card, prompt chips, Upload game files, Connect agent).
- **Inbox, Live DMs & Notifications (`23`–`28`):** Unified Inbox (`All | Chats | Anonymous | Groups`), live peer DM conversation (`Private chat`, lemon outgoing bubble), and grouped Notifications (`Today` / `This week` + filter chips).
- **Profile, Settings, Membership Paywall, Light/Dark Arabic RTL & Deep Links (`29`–`52`):** Purple self-profile & teal peer-profile gradient headers, Settings (`Search settings`, Account, Privacy & safety, AI agents, Membership), ONVO Plus Membership paywall, full OLED Dark Mode + Arabic RTL mirroring on iOS (`44-rtl-home`..`48-rtl-profile`, `rtl_verified: true`, mirrored 5-tab bar `الرئيسية | الألعاب | ابنِ | الرسائل | أنت`), and `onvo://profile/onvo_peer_9052cd` deep link directly into peer profile on both platforms.
