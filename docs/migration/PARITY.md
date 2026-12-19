# ONVO Mobile — iOS → KMP Parity Checklist

Tracks 1:1 migration of all **133 Swift files** under `ONVO-me/onvo@4f94027a:apps/ios/Sources/` (Appendix A.1–A.4), supporting non-Swift files (Appendix A.5), and all **29 iOS bugs** remediated during conversion (§2.9).

**Final Status Snapshot (PRs #1–#45 — ALL MERGED on `main@4382207`):**
- **133 / 133** Swift files mapped, implemented, and **MERGED** on `main` (`0` pending, `0` open PRs; final shell DI wiring PR #39 + iOS klib fix PR #40 + 5 live E2E polish PRs #41–#45 merged).
- **29 / 29** §2.9 iOS bugs fixed and **MERGED** on `main`.
- **CI Verified Green:** Light CI [`50544240172`](https://github.com/ONVO-me/onvo-mobile/actions/runs/50544240172) (strict `ios-klib` gating across all 7 modules), Android API 35 KVM E2E [`50544240175`](https://github.com/ONVO-me/onvo-mobile/actions/runs/50544240175) (5/5 pass, 0 skips, Arabic RTL verified), iOS-on-Linux preflight [`50544240206`](https://github.com/ONVO-me/onvo-mobile/actions/runs/50544240206).
- **409 / 409** literal `tr()` / `trNow()` / `UiText.Resource()` keys verified present in both `en.json` and `ar.json` (1,110 total keys, 0 missing).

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
