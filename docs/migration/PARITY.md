# ONVO Mobile — iOS → KMP Parity Checklist

Tracks 1:1 migration of all **133 Swift files** under `ONVO-me/onvo@4f94027a:apps/ios/Sources/` (Appendix A.1–A.4), supporting non-Swift files (Appendix A.5), and all **29 iOS bugs** to fix during conversion (§2.9).

**Status Legend:**
- `[ ] Pending` — Not yet ported (or still on RN-era baseline code)
- `[~] In Progress (PR #N)` — Active PR open awaiting review/merge
- `[x] Merged (PR #N)` — Ported and merged to `main`
- `[-] Retired / Replaced` — Intentionally not ported (replaced by KMP stdlib/Ktor/Koin or dead code deleted)

---

## A.1 `App/` (4), `Config/` (1), `Demo/` (1), `Localization/` (2) — 8 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | Notes |
|---|---|---|---|---|
| `[ ]` | `App/OnvoApp.swift` | `composeApp/.../App.kt` + `iosApp/iOSApp.swift` | `shell` / `platform-ios` | Koin, theme, locale, `LayoutDirection`; Swift host mounts `MainViewController()` |
| `[ ]` | `App/RootView.swift` | `composeApp/.../App.kt` (`LaunchView` + signed-out/in) | `shell` | Reactive `OnvoLocaleProvider` (no tree rebuild on locale switch) |
| `[ ]` | `App/AppModel.swift` | `:presentation` `AppSessionViewModel` + `:domain` `AppEvents` | `shell` / `core-data` | `AppStatus`, `reconcilePendingEntitlements`, optimistic badges, `signOutLocally` |
| `[ ]` | `App/PushNotifications.swift` | `:platform/iosMain` `IosPush.kt` + `iosApp/AppDelegate.swift` + `:domain` `DeepLinkParser` | `platform-ios` / `core-data` | APNs→FCM, contextual push + 500 ms ATT, cold-start tap routing, `PushRecipientGate` |
| `[ ]` | `Config/OnvoConfig.swift` | `:data/.../config/BackendConfig.kt` + `IosBaseUrl.kt` | `core-data` / `platform-ios` | Reads `ONVO_API_BASE_URL`, `ONVO_FB_APP_ID`, `SCSDK_CLIENT_ID` |
| `[ ]` | `Demo/DemoMode.swift` | `:data/commonTest` fixtures (optional debug `MockEngine`) | `core-data` | Fix missing `sender_id` in `dmThread` fixture (Bug #3) |
| `[~]` | `Localization/L.swift` | `:ui/.../common/I18n.kt` (`tr()`, `trNow()`, `OnvoStrings`) | `design-system` | **PR #5 open** — Flat `{var}` JSON in `ui/src/commonMain/composeResources`; instant EN/AR switch |
| `[~]` | `Localization/LSeed.swift` | Merged into `ui/.../composeResources/files/i18n/{en,ar}.json` | `design-system` | **PR #5 open** — 1,110 keys (687 `main` + 18 `LSeed` + 35 feature + 370 non-AI `mainsa`) (Bug #4) |

---

## A.2 `Core/` — Auth (7), Extensions (1), Models (11), Networking (18), Util (7) — 44 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | Notes |
|---|---|---|---|---|
| `[ ]` | `Core/Auth/AppleSignIn.swift` | `:platform/iosMain` `IosAuth.kt` + Swift bridge | `platform-ios` | Add SHA-256 `nonce` (Bug #21) |
| `[ ]` | `Core/Auth/AuthAPI.swift` | `:data/.../auth/AuthRepositoryImpl.kt` | `core-data` | 19 auth ops incl. 2-step password reset |
| `[~]` | `Core/Auth/AuthModels.swift` | `:domain` `AppStatus`/`WebModal`/`AppDialog` + `:data` `AuthDtos.kt` | `core-data` | **PR #10 open** — `StatusRepository`, `AppStatus`, `WebModal`, `AppDialog` |
| `[ ]` | `Core/Auth/Authenticator.swift` | `:data/.../http/ApiClient.kt` (`OnvoAuthPlugin`) | `core-data` | Single-flight refresh, `SessionGeneration`, anon mint, proactive `accessExpiry` (Bug #28) |
| `[ ]` | `Core/Auth/OAuthAttempt.swift` | `:data/.../auth/OAuthAttempt.kt` + `commonTest` | `core-data` | Client UUID `nonce` + strict `onvo://oauth/{p}/callback` validation |
| `[ ]` | `Core/Auth/OAuthWebSession.swift` | `:platform/iosMain` `IosWebOAuthLauncher` | `platform-ios` | `ASWebAuthenticationSession`, `ephemeral = false` |
| `[ ]` | `Core/Auth/TokenStore.swift` | `:platform/iosMain` `IosKeychainStorage` + `LegacyIosSessionMigrator` | `platform-ios` | Migrate `me.onvo.app.tokens` → `me.onvo.secure`; keep old keys for 1 release |
| `[ ]` | `Core/Extensions/Collections.swift` | `:core` `CollectionExt.kt` | `core-data` | Pure Kotlin `appendDeduplicated` / `distinctBy` |
| `[ ]` | `Core/Models/Author.swift` | `:domain` `User` / `Author` | `core-data` | Flexible ID, `isFollowing`, `followRequested`, optional `mainsa` fields |
| `[~]` | `Core/Models/Catalog.swift` | `:domain` `CatalogItem` / `CatalogKind` | `core-data` | **PR #10 open** — `Movie`, `Television`, `Song` |
| `[ ]` | `Core/Models/Category.swift` | `:domain` `Category` enum (12 cases, 6 featured) | `core-data` | Topic tags |
| `[ ]` | `Core/Models/Conversation.swift` | `:domain` `DirectConversation` / `DirectMessage` | `core-data` | Add optional `media_type`/`media_url`/`media` + `peerIsVerified` |
| `[ ]` | `Core/Models/Message.swift` | `:domain/.../messaging/Message.kt` | `core-data` | Universal DTO + `SenderHint` + `SentStatus` + `Question`/`Quote` |
| `[~]` | `Core/Models/Notification.swift` | `:domain` `AppNotification` + `:data` mapper | `core-data` | **PR #8/#10 open** — Fix `"bookmark"` drop (Bug #19); 3-actor grouping; preview suppression |
| `[ ]` | `Core/Models/Preferences.swift` | `:domain` + `:data` `@SerialName` DTOs | `core-data` | `Safety` (7), `Inbox` (5), `Notifications` (7) |
| `[ ]` | `Core/Models/Profile.swift` | `:domain` `Profile`, `LinkType` (16), `Account` | `core-data` | `plusActive`, `tagline`, `givenName`, `country`, `gender`, optional `profileAppearance` |
| `[ ]` | `Core/Models/SettingsModels.swift` | `:domain` `SettingsInfo`, `OgPrefs`, `SenderRegion`, `DeviceSession`, `BlockedRow`, `PlusStatus`, `DailySchedule` | `core-data` | Include `lat`/`lng`/`precise` (Bug #27) |
| `[ ]` | `Core/Models/Story.swift` | `:domain` `Story`, `StoryViewer`, `StoryComment` | `core-data` | Recursive anonymous replies + optional `expiresAt` |
| `[~]` | `Core/Models/Thread.swift` | `:domain/.../thread/ThreadAdapter.kt` | `core-data` | **PR #8 open** — Root/legacy heuristic + iterative cycle-safe DFS depth-2 cap |
| `[ ]` | `Core/Networking/APIClient.swift` | `:data/.../http/ApiClient.kt` | `core-data` | Ktor `HttpClient`, origin-scoped bearer, 20/30 s timeouts |
| `[ ]` | `Core/Networking/APIEnvelope.swift` | `:data/.../http/ApiEnvelope.kt` | `core-data` | `{data, meta}` + `{error: {code, message, details}}` |
| `[~]` | `Core/Networking/APIError.swift` | `:core` `AppError` + `:data` error mapper | `core-data` | **PR #10 open** — Typed auth errors (`NoCredentials`, `OAuthOnly`, `InvalidCredentials`, `OAuthFailed`) |
| `[ ]` | `Core/Networking/APIResponses.swift` | `:data/.../http/ApiResponses.kt` | `core-data` | `Page<T>`, `ArrayPage`, `StoriesPage`, mutation acks |
| `[-]` | `Core/Networking/AnyEncodable.swift` | Replaced by `kotlinx.serialization` `JsonObject` | `core-data` | Swift type-erasure wrapper not needed in Kotlin |
| `[ ]` | `Core/Networking/Endpoint.swift` | `:data/.../config/BackendConfig.kt` (`ApiV3`) | `core-data` | Auth modes (`none`/`user`/`anonOrUser`) + cache flags |
| `[~]` | `Core/Networking/EngageAPI.swift` | `:data/.../repository/RealRepositories.kt` | `core-data` | **PR #10 open** — Likes, bookmarks, follows, follow-requests, followers/remove, reports |
| `[-]` | `Core/Networking/HTTPMethod.swift` | Replaced by Ktor `io.ktor.http.HttpMethod` | `core-data` | Built-in to Ktor |
| `[~]` | `Core/Networking/MessagesAPI.swift` | `:data/.../repository/RealRepositories.kt` | `core-data` | **PR #10 open** — 11 ops incl. `unsend`, `sender-location`, anonymous `sendQuestion` |
| `[~]` | `Core/Networking/NotificationsAPI.swift` | `:data/.../repository/` (`Notifications`, `DMs`, `Devices`, `Subscriptions`) | `core-data` | **PR #10 open** — Wired `dms/unread/count` (Bug #9) & `subscriptions/apple` |
| `[-]` | `Core/Networking/OnvoAPI.swift` | Replaced by Koin repository injection | `core-data` | 15 namespaces mapped to domain repositories |
| `[~]` | `Core/Networking/PostsAPI.swift` | `:data/.../repository/FeedRepositoryImpl.kt` + `MediaCatalog` | `core-data` | **PR #10 open** — 14 ops incl. explore, thread, inbox, sent, bookmarks, `searchCatalog` |
| `[ ]` | `Core/Networking/ResponseCache.swift` | `:data/.../cache/ResponseCache.kt` | `core-data` | 6 MiB LRU, 14-day TTL, SHA-256 scope `vuse ?? anonVuse ?? "guest"` |
| `[~]` | `Core/Networking/SettingsAPI.swift` | `:data/.../repository/RealRepositories.kt` + `AccountControlsImpl.kt` | `core-data` | **PR #10 open** — 19 ops incl. `schedules`, `blocked-words`, `og`, `SettingsInfo` |
| `[~]` | `Core/Networking/StoriesAPI.swift` | `:data/.../repository/RealRepositories.kt` + `StoryDiscussionImpl.kt` | `core-data` | **PR #10 open** — 14 story ops |
| `[~]` | `Core/Networking/TimelineAPI.swift` | `:data/.../repository/FeedRepositoryImpl.kt` | `core-data` | **PR #10 open** — `feed/home`, `seen`, `events` |
| `[~]` | `Core/Networking/UploadsAPI.swift` | `:data/.../repository/MediaRepositoryImpl.kt` | `core-data` | **PR #6 open** — `uploads/permit` + `uploads/status/{id}` 202 polling |
| `[~]` | `Core/Networking/UsersAPI.swift` | `:data/.../repository/UserRepositoryImpl.kt` | `core-data` | **PR #10 open** — Profile, search, suggested, `mutes`, follows |
| `[-]` | `Core/Util/AnyCodable.swift` | Replaced by `kotlinx.serialization.json.JsonElement` | `core-data` | Built-in to `kotlinx.serialization` |
| `[ ]` | `Core/Util/DecodingHelpers.swift` | `:data/.../http/FlexibleIdSerializer.kt` | `core-data` | String/Int/Double → `String` |
| `[ ]` | `Core/Util/DeviceInfo.swift` | `:platform` `PlatformInfo` (`IosPlatform.kt`) | `platform-ios` | `platform`, `osVersion`, `deviceModel`, `deviceId`, `appVersion` |
| `[~]` | `Core/Util/MediaUploader.swift` | `:data` `MediaUploader` + `:platform` `ImageResizer` | `core-data` / `platform-ios` | **PR #6 open** — Pixel-correct resize 512/1440/1280 px (Bug #1) + 202 polling 1.5 s × 20 |
| `[~]` | `Core/Util/RelativeTime.swift` | `:core/.../time/RelativeTime.kt` | `core-data` | **PR #8 open** — Localized EN + AR `short()`, `full()`, `timestamp()` (Bug #29) |
| `[~]` | `Core/Util/TextDirection.swift` | `:ui/.../common/I18n.kt` (`isRtlText`, `autoDirection`) | `design-system` | **PR #5 open** — First-strong BiDi detection |
| `[ ]` | `Core/Util/ThreadCache.swift` | `:data/.../cache/ThreadCache.kt` | `core-data` | In-memory FIFO 80 `postId → answerId`; clear on logout/relationship change |

---

## A.3 `DesignSystem/` — Components (13), Glass (2), Theme (4) — 19 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | Notes |
|---|---|---|---|---|
| `[ ]` | `DesignSystem/Components/Avatar.swift` | `:ui/.../common/Avatar.kt` | `design-system` | Coil 3 w/ `fallbackUrl` retry + guest mask |
| `[~]` | `DesignSystem/Components/CachedAsyncImage.swift` | `:ui/.../image/OnvoImageLoader.kt` | `design-system` | **PR #5 open** — Coil 3, 64 MB mem / 256 MB disk cache |
| `[-]` | `DesignSystem/Components/ComingSoonView.swift` | Delete | `design-system` | Dead code (0 callers) |
| `[ ]` | `DesignSystem/Components/EmptyArt.swift` | `:ui/.../common/EmptyArt.kt` | `design-system` | 11 Compose `Canvas` vector arts |
| `[ ]` | `DesignSystem/Components/EmptyStateView.swift` | `:ui/.../common/EmptyStateView.kt` | `design-system` | `EmptyStateView` + `ErrorStateView` |
| `[ ]` | `DesignSystem/Components/ImageCropper.swift` | `:ui/.../common/ImageCropper.kt` | `design-system` | 1–5× zoom + 4:5 / 9:16 / 1:1 crop |
| `[ ]` | `DesignSystem/Components/MediaEmbed.swift` | `:ui/.../common/MediaEmbed.kt` | `design-system` | `CatalogLabel`, `QuotedPostCard`, pooled `VideoPlayerSurface` (Bug #8) |
| `[ ]` | `DesignSystem/Components/MediaPickerField.swift` | `:platform` `ImagePicker` + `:ui` picker button | `platform-ios` / `feature-feed` | Images-only w/ clear unsupported-video message (Bug #2) |
| `[ ]` | `DesignSystem/Components/OnvoBackdrop.swift` | `:ui/.../common/OnvoBackdrop.kt` | `design-system` | Layered radial gradients |
| `[ ]` | `DesignSystem/Components/Skeleton.swift` | `:ui/.../common/Skeleton.kt` | `design-system` | Alpha pulse shimmer + `SkeletonThreadCard` + `StoriesSkeleton` |
| `[ ]` | `DesignSystem/Components/SocialBrand.swift` | `:ui/.../common/SocialBrand.kt` | `design-system` | 16 brand colors + resized `social_*` icons (Bug #5) |
| `[~]` | `DesignSystem/Components/Toast.swift` | `:ui/.../common/ToastHost.kt` | `design-system` | **PR #5 open** — Snackbar (success/info) + dialog (error; Nativra in PR 2) |
| `[ ]` | `DesignSystem/Components/UserRow.swift` | `:ui/.../common/UserRow.kt` | `design-system` | Reusable row + `FollowButton` glass capsule |
| `[~]` | `DesignSystem/Glass/GlassControls.swift` | `:ui/.../theme/OnvoGlass.kt` | `design-system` | **PR #5 open** — `OnvoGlassButton`, `OnvoGlassIconButton`, `GlassContainer`, `pressScale` |
| `[~]` | `DesignSystem/Glass/GlassKit.swift` | `:ui/.../theme/OnvoGlass.kt` | `design-system` | **PR #5 open** — Compose glass kit (Nativra Liquid Glass in PR 2) |
| `[ ]` | `DesignSystem/Theme/AppSettings.swift` | `:data/.../preferences/LanguageRepositoryImpl.kt` + `KvStore` | `core-data` / `platform-ios` | Migrate `onvo_theme`/`onvo_lang` → `theme`/`lang`; default EN |
| `[~]` | `DesignSystem/Theme/OnvoColor.swift` | `:ui/.../theme/OnvoColors.kt` | `design-system` | **PR #5 open** — Explicit light/dark semantic iOS palette |
| `[~]` | `DesignSystem/Theme/OnvoLayout.swift` | `:ui/.../theme/{OnvoSpacing,OnvoShapes,OnvoTypography}.kt` | `design-system` | **PR #5 open** — Radius 8/11/14/18/22/999; Spacing 4/8/12/16/24/32; SF-like typography |
| `[~]` | `DesignSystem/Theme/OnvoSurface.swift` | `:ui/.../theme/OnvoSurface.kt` | `design-system` | **PR #5 open** — `Modifier.onvoControlSurface(shape)` |

---

## A.4 `Features/` — 62 Swift Files

| Status | iOS File | Target KMP Module / File | Owner | Notes |
|---|---|---|---|---|
| `[ ]` | `Features/Auth/AuthView.swift` | `:ui/.../feature/auth/AuthRoot.kt` + `AuthViewModel` | `shell` | Login/signup, Apple/Google/X, help menu, typed error mapping |
| `[ ]` | `Features/Auth/ForgotPasswordSheet.swift` | `:ui/.../feature/auth/ForgotPasswordRoot.kt` | `shell` | 3-step `request → submit (8-char) → done` |
| `[ ]` | `Features/Common/FollowableUserRow.swift` | `:ui/.../feature/social/FollowableUserRow.kt` | `feature-feed` | Inline non-optimistic follow + `SuggestedCarousel` |
| `[ ]` | `Features/Common/PeopleListSheet.swift` | `:ui/.../feature/social/PeopleListSheet.kt` | `feature-feed` | Likers / Reposters segmented sheet |
| `[~]` | `Features/Common/PostShare.swift` | `:domain/.../share/PostShareFormatter.kt` | `core-data` | **PR #8 open** — Grapheme-aware 280 budget, `←`/`→` for Arabic |
| `[ ]` | `Features/Common/ReportSheet.swift` | `:ui/.../feature/social/ReportSheet.kt` | `feature-feed` | 6 reasons + optional note |
| `[ ]` | `Features/Common/SafariView.swift` | `:platform` `InAppBrowser` (`SFSafariVC` / Custom Tabs) | `platform-ios` | Bio links & legal URLs |
| `[ ]` | `Features/Common/ShareSheet.swift` | `:ui/.../feature/share/ShareSheet.kt` | `share-cards` | Link + Card modes, RFC 3986 fix (Bug #6), RTL chevron (Bug #25), cached previews |
| `[ ]` | `Features/Common/ThreadEngaging.swift` | `:domain` `PostInteractionStore` + `:presentation` | `core-data` / `feature-feed` | Optimistic like/bookmark/repost w/ reconcile & rollback |
| `[~]` | `Features/Common/ThreadListModel.swift` | `:presentation/.../home/ThreadListViewModel.kt` + `:ui` `ThreadFeed` | `feature-feed` | **PR #3 open** (`ThreadListViewModel` + retryable paging) |
| `[ ]` | `Features/Common/WebAdModal.swift` | `:ui/.../navigation/WebAdModal.kt` | `shell` | `window.onvo.*` JS bridge, countdown, `POST webviews/{id}/seen` |
| `[ ]` | `Features/Compose/CatalogButton.swift` | `:ui/.../feature/compose/CatalogSheet.kt` | `feature-feed` | `movie`/`tv`/`song`, 350 ms debounce, ≥2 chars |
| `[ ]` | `Features/Compose/Composers.swift` | `:ui/.../feature/compose/*` (6 consolidated composers) | `feature-feed` | Fix `EditMessageSheet` title (Bug #15) + char limits (Bug #28) |
| `[ ]` | `Features/DMs/DMConversationsView.swift` | `:ui/.../feature/dms/DirectMessagesRoot.kt` | `feature-messaging` | Unread capsule, pull-to-refresh, pagination, `dms/unread/count` (Bug #9) |
| `[ ]` | `Features/DMs/DMThreadView.swift` | `:ui/.../feature/dms/DirectThreadRoot.kt` | `feature-messaging` | 5,000-char cap, `autoDirection()`, optional media DMs |
| `[ ]` | `Features/Discover/DiscoverView.swift` | `:ui/.../feature/search/DiscoverRoot.kt` | `feature-feed` | 6/12 topics, 280 ms debounce search, real error state |
| `[ ]` | `Features/Inbox/BookmarksView.swift` | `:ui/.../feature/home/BookmarksRoot.kt` | `feature-feed` | Thin wrapper over `ThreadFeed` |
| `[ ]` | `Features/Inbox/InboxView.swift` | `:ui/.../feature/messages/InboxRoot.kt` | `feature-messaging` | 3 tabs, focus mode, harm blur, flush `markSeen` on dispose (Bug #10) |
| `[ ]` | `Features/Inbox/SenderInfoSheet.swift` | `:ui/.../feature/messages/SenderInfoSheet.kt` | `feature-messaging` | Plus-gated hint/location/device; show errors + `lat`/`lng` (Bug #27) |
| `[ ]` | `Features/Notifications/NotificationsView.swift` | `:ui/.../feature/notifications/NotificationsRoot.kt` | `feature-messaging` | All 9 types incl. `bookmark` (Bug #19), 4 filters, 3-avatar grouping, follow requests |
| `[ ]` | `Features/Profile/AvatarViewer.swift` | `:ui/.../feature/media/AvatarViewer.kt` | `feature-profile-stories` | Unified `pointerInput` pinch + drag-dismiss |
| `[ ]` | `Features/Profile/FollowList.swift` | `:ui/.../feature/profile/ProfilePeopleRoot.kt` | `feature-profile-stories` | Followers/following + own Remove confirm dialog |
| `[ ]` | `Features/Profile/OnvoLinkView.swift` | `:ui/.../feature/qr/OnvoLinkRoot.kt` (`qrose`) | `feature-profile-stories` | Cached QR + localized self-test that re-enables on error (Bug #24, #25) |
| `[ ]` | `Features/Profile/ProfileModel.swift` | `:presentation/.../profile/ProfileViewModel.kt` | `feature-profile-stories` | Generation guard, lock/mute, PR #7 pagination fix |
| `[ ]` | `Features/Profile/ProfileView.swift` | `:ui/.../feature/profile/ProfileRoot.kt` | `feature-profile-stories` | Neutral header, 82 dp avatar, story ring (own stories), Plus badge, 16 social links |
| `[~]` | `Features/Settings/EditFieldView.swift` | `:ui/.../feature/settings/EditFieldRoot.kt` | `feature-settings` | **PR #7 open (VM)** — 300 ms debounced username availability check |
| `[~]` | `Features/Settings/OGLinkCardEditor.swift` | `:ui/.../feature/settings/OgLinkCardRoot.kt` | `feature-settings` | **PR #7 open (VM/codec)** — sRGB hex clamping (Bug #26) |
| `[~]` | `Features/Settings/PremiumView.swift` | `:ui/.../feature/premium/PremiumRoot.kt` | `feature-settings` | **PR #7 open (logic)** — Active/syncing/buy, Annual pre-select, **Keep Restore (D-003)** |
| `[ ]` | `Features/Settings/SafetyDetailViews.swift` | `:ui/.../feature/settings/SafetySubRoots.kt` | `feature-settings` | Blocked words (VM in PR #7) + Blocked accounts (incl. guest `vuse`) |
| `[ ]` | `Features/Settings/SettingsDetailViews.swift` | `:ui/.../feature/settings/SettingsSubRoots.kt` | `feature-settings` | EditProfile (Bug #13), Account (Bug #12), ChangePassword (VM in PR #7), Sessions |
| `[~]` | `Features/Settings/SettingsModel.swift` | `:presentation/.../settings/SettingsViewModel.kt` | `feature-settings` | **PR #7 open (logic/VMs)** — Hydration guard (Bug #11), local-TZ schedule codec (Bug #14) |
| `[ ]` | `Features/Settings/SettingsView.swift` | `:ui/.../feature/settings/SettingsRoot.kt` | `feature-settings` | 10 rows + Sign Out; no initial POST (Bug #11); local-TZ schedules (Bug #14) |
| `[ ]` | `Features/Settings/StoreKitManager.swift` | `:platform/iosMain` `IosBillingManager` + `iosApp/StoreKitBridge.swift` | `platform-ios` | App-scoped singleton, `Transaction.updates` at launch, `appAccountToken` fix (Bug #20) |
| `[ ]` | `Features/Share/Cards/ShareCardTemplate.swift` | `:ui/.../feature/share/ShareCardTemplate.kt` | `share-cards` | 12 templates (+ `.country` from `mainsa`), 6 free + 6 Plus |
| `[ ]` | `Features/Share/Cards/ShareCardData.swift` | `:ui/.../feature/share/ShareCardData.kt` | `share-cards` | Value model + derived `initial`/`handle`/`footer` |
| `[ ]` | `Features/Share/Cards/ShareCardChrome.swift` | `:ui/.../feature/share/ShareCardChrome.kt` | `share-cards` | Palettes, `SoftGlow`, `QAConnectorBlock`, `CardEditorial`, `CardPortrait`, `SeededRng` |
| `[ ]` | `Features/Share/Cards/ShareCardRenderer.swift` | `:ui/.../feature/share/ShareCardRenderer.kt` | `share-cards` | `360×640 dp @ 3×` (`1080×1920` PNG) + IG/Snap/Photos via `:platform` |
| `[ ]` | `Features/Share/Cards/NoirCard.swift` | `:ui/.../feature/share/cards/NoirCard.kt` | `share-cards` | Free template #1 |
| `[ ]` | `Features/Share/Cards/MonoCard.swift` | `:ui/.../feature/share/cards/MonoCard.kt` | `share-cards` | Free template #2 (serif) |
| `[ ]` | `Features/Share/Cards/ContainerCard.swift` | `:ui/.../feature/share/cards/ContainerCard.kt` | `share-cards` | Free template #3 |
| `[ ]` | `Features/Share/Cards/AuroraCard.swift` | `:ui/.../feature/share/cards/AuroraCard.kt` | `share-cards` | Plus template #4 (`SeededRng` seed 9) |
| `[ ]` | `Features/Share/Cards/SunsetCard.swift` | `:ui/.../feature/share/cards/SunsetCard.kt` | `share-cards` | Plus template #5 |
| `[ ]` | `Features/Share/Cards/MinimalCard.swift` | `:ui/.../feature/share/cards/MinimalCard.kt` | `share-cards` | Plus template #6 |
| `[ ]` | `Features/Share/Cards/FrostCard.swift` | `:ui/.../feature/share/cards/FrostCard.kt` | `share-cards` | Plus template #7 |
| `[ ]` | `Features/Share/Cards/RetroCard.swift` | `:ui/.../feature/share/cards/RetroCard.kt` | `share-cards` | Plus template #8 |
| `[ ]` | `Features/Share/Cards/BubbleCard.swift` | `:ui/.../feature/share/cards/BubbleCard.kt` | `share-cards` | Plus template #9 |
| `[ ]` | `Features/Share/Cards/MidnightCard.swift` | `:ui/.../feature/share/cards/MidnightCard.kt` | `share-cards` | Free template #10 (`SeededRng` seed 42) |
| `[ ]` | `Features/Share/Cards/SpotlightCard.swift` | `:ui/.../feature/share/cards/SpotlightCard.kt` | `share-cards` | Free template #11 |
| `[ ]` | `Features/Share/Cards/OceanCard.swift` | `:ui/.../feature/share/cards/OceanCard.kt` | `share-cards` | Free template #12 |
| `[ ]` | `Features/Shell/AppShell.swift` | `:ui/.../navigation/OnvoNavHost.kt` | `shell` | 5-tab Nativra shell, badges, `WebAdModal`, `AppDialog`, `consumePending()` |
| `[ ]` | `Features/Shell/AppearanceSheet.swift` | `:ui/.../navigation/AppearanceSheet.kt` | `shell` | Theme + EN/AR pickers synced to server |
| `[ ]` | `Features/Shell/NavigationDestinations.swift` | `:ui/.../navigation/OnvoNavHost.kt` | `shell` | Nav3 `entryProvider` |
| `[~]` | `Features/Shell/Route.swift` | `:ui/.../navigation/Routes.kt` | `shell` | **PR #4 open** — `@Serializable OnvoRoute`, saved back stacks, iOS edge swipe-back |
| `[ ]` | `Features/Shell/VerifyEmailBanner.swift` | `:ui/.../navigation/VerifyEmailBanner.kt` | `shell` | Per-`userId` dismiss key (Bug #7) |
| `[ ]` | `Features/Stories/StoriesRow.swift` | `:presentation` `StoriesViewModel` + `:ui/.../stories/StoriesRow.kt` | `feature-profile-stories` | Persistent `+` add-story button (Bug #17) |
| `[ ]` | `Features/Stories/StoryDeepLinkView.swift` | `:ui/.../stories/StoryDeepLinkRoot.kt` | `feature-profile-stories` | Show error UI on 404 (Bug #18) |
| `[ ]` | `Features/Stories/StorySheets.swift` | `:ui/.../stories/StorySheets.kt` | `feature-profile-stories` | Comments, Viewers, AddStory (9:16); full i18n (Bug #25) |
| `[ ]` | `Features/Stories/StoryViewerScreen.swift` | `:ui/.../stories/StoryViewerRoot.kt` | `feature-profile-stories` | 3-page window, gesture arbitration, monotonic 5 s timer, lifecycle pause, captions, story share URL (Bug #16) |
| `[ ]` | `Features/Timeline/ThreadCard.swift` | `:ui/.../feature/home/ThreadCard.kt` | `feature-feed` | Q&A rail, unified menu w/ `ThreadDetail`, confirm mute/block, edit/quote refresh (Bug #23) |
| `[ ]` | `Features/Timeline/ThreadDetailView.swift` | `:presentation` + `:ui/.../feature/home/detail/ThreadDetailRoot.kt` | `feature-feed` | Depth-2 replies, pending retry, shared `PostActionsHost` toolbar (Bug #23) |
| `[~]` | `Features/Timeline/TimelineModel.swift` | `:presentation/.../home/HomeViewModel.kt` | `feature-feed` | **PR #3 open** (Explore fallback, `SeenBatcher` reset on refresh, retryable paging — Bug #22) |
| `[ ]` | `Features/Timeline/TimelineView.swift` | `:ui/.../feature/home/HomeRoot.kt` | `feature-feed` | Stories rail, index-3 carousel, compose FAB, real error messages (Bug #22) |

*(Total Swift files: 8 + 44 + 19 + 62 = **133 / 133**.)*

---

## A.5 Non-Swift Assets, Configs, Tests & Tooling

| Status | Source Path (`apps/ios`) | Target Destination / Disposition | Owner |
|---|---|---|---|
| `[ ]` | `project.yml`, `Info.plist`, `Onvo.entitlements` | `iosApp/iosApp/{Info.plist,iosApp.entitlements}` + `xtool.yml` (NO committed `GoogleService-Info.plist`) | `platform-ios` / `ci` |
| `[ ]` | `Onvo.storekit` | `iosApp/` local StoreKit test config (group ID reconciled with ASC `21708846`) | `platform-ios` |
| `[~]` | `Resources/Localization/{en,ar}.json` | `ui/src/commonMain/composeResources/files/i18n/{en,ar}.json` (+ 18 `LSeed` + `mainsa` non-AI keys) | `design-system` (`PR #5`) |
| `[ ]` | `Resources/Assets.xcassets` (21 entries) | `AppIcon`, `OnvoWordmark`, `GoogleLogo`, `XLogo` (`PR #5`), 16 resized `social_*` icons; delete `OnvoMark` | `design-system` / `platform-ios` |
| `[~]` | `Tests/ThreadNavigationTests.swift` | `:domain/commonTest` + `:data/commonTest` (`kotlin.test`) | `core-data` (`PR #8`) |
| `[-]` | `_backup/media/` (5 files) | Retired (superseded by `Catalog`) | `foundation` |
| `[-]` | `AppStore/` | Marketing assets only (not shipped in client repo) | — |

---

## §2.9 iOS Bug Remediation Tracker (29 / 29)

| # | Bug Summary | Owner | Status |
|---|---|---|---|
| 1 | `MediaUploader` downscales in points instead of pixels (512/1440/1280 px) | `core-data` / `platform-ios` | `[~]` PR #6 |
| 2 | `MediaPickerField` offers `.videos` then silently drops video | `feature-feed` / `platform-ios` | `[ ]` |
| 3 | `DemoFixtures.dmThread` omits `sender_id` | `core-data` | `[ ]` |
| 4 | 18 `LSeed.swift` keys missing from `en.json`/`ar.json` | `design-system` | `[~]` PR #5 |
| 5 | `social_an.png` is 8333×8196 px (767 KB) | `design-system` | `[ ]` |
| 6 | `shareEnc` uses `.urlQueryAllowed` (fails on `&`, `=`, `+`, `#`) | `share-cards` | `[ ]` |
| 7 | `VerifyEmailBanner` dismiss never resets across accounts | `shell` | `[ ]` |
| 8 | `MediaEmbed` creates `AVPlayer` inside `body` | `design-system` / `platform-ios` | `[ ]` |
| 9 | DM unread counter coupled to `markInboxAnswered()`; `dms/unread/count` unused | `core-data` / `feature-messaging` | `[~]` PR #10 |
| 10 | Inbox `markSeen` flushes only at ≥5 with no dispose flush | `feature-messaging` | `[ ]` |
| 11 | `PrefToggleList` fires spurious POST on hydrate | `feature-settings` | `[~]` PR #7 |
| 12 | `AccountView` `gender` compares against stale `vm.info` | `feature-settings` | `[~]` PR #7 |
| 13 | `EditProfileView.linkKeys` ignores `title` | `feature-settings` | `[~]` PR #7 |
| 14 | `ScheduleView` hardcoded to UTC | `feature-settings` | `[~]` PR #7 |
| 15 | `EditMessageSheet` title uses `settings.profileForm.save` | `feature-feed` | `[ ]` |
| 16 | `StoryViewerScreen`: missing captions, edit sync, share URL, background pause, timer drift | `feature-profile-stories` | `[ ]` |
| 17 | `StoriesRow` hides `+` when user has active story | `feature-profile-stories` | `[ ]` |
| 18 | `StoryDeepLinkView` silently dismisses on 404 | `feature-profile-stories` | `[ ]` |
| 19 | `Notification.swift` drops `"bookmark"` in-app | `core-data` / `feature-messaging` | `[~]` PR #4/#8/#10 |
| 20 | `StoreKitManager` view-scoped; non-`UInt64` user ID silent fail | `platform-ios` | `[ ]` |
| 21 | `AppleSignIn` missing SHA-256 nonce | `platform-ios` | `[ ]` |
| 22 | `TimelineModel` permanently stops paging on transient error; `flushedSeen` never resets; error message dropped | `feature-feed` | `[~]` PR #3 |
| 23 | `ThreadCard` edit/quote don't refresh; block lacks confirm; `ThreadDetail` menu drifts | `feature-feed` | `[ ]` |
| 24 | `OnvoLinkView` recreates `CIContext` per render; self-test locks disabled on error | `feature-profile-stories` | `[ ]` |
| 25 | `ShareSheet` non-mirroring chevron; hardcoded English in Stories & OnvoLink | `share-cards` / `feature-profile-stories` | `[ ]` |
| 26 | `OGLinkCardEditor` orphaned; P3 color hex clamping | `feature-settings` | `[~]` PR #7 |
| 27 | `SenderInfoSheet` ignores `lat`/`lng`/`precise` & swallows errors | `core-data` / `feature-messaging` | `[~]` PR #10 |
| 28 | Zero composer char limits; offline bootstrap treated as signed-out; unused `accessExpiry`; logout skips FCM delete | `feature-feed` / `core-data` / `platform-ios` | `[ ]` |
| 29 | `RelativeTime.short()` is English-only | `core-data` | `[~]` PR #8 |
