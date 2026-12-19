# ONVO Mobile — Secrets & Sensitive Inputs Registry

`https://github.com/ONVO-me/onvo-mobile` is a **public repository**. This document consolidates all required GitHub Actions secrets, sensitive platform inputs, and public-repo safety policies from `docs/ci-secrets.md` (owned by `ci`, synced here once `ios-linux` / `android-e2e` PRs land) and every PR's `"Secrets needed"` section.

---

## 1. Non-Negotiable Public Repo Rules

1. **Never commit credentials or licensed platform blobs:**
   - No `GoogleService-Info.plist`, `google-services.json`, Firebase Admin JSON (`firebase.json`), API keys, OAuth client secrets, `.env` files, Android release keystores (`.jks`/`.keystore`), or Apple signing certificates / provisioning profiles.
   - No licensed Apple SDKs, Xcode toolchains, simulator runtimes, or simulator assets in Git.
2. **Never log or upload sensitive inputs as artifacts:**
   - Every workflow that unpacks Apple inputs or Firebase config files MUST scrub them in an `if: always()` cleanup step.
   - Artifact uploads are restricted to public build outputs (debug APKs, JUnit XML, ktlint/detekt HTML, UI screenshots).
3. **Graceful skip when optional heavy secrets are absent:**
   - Light CI (`ci.yml`) MUST succeed with **zero secrets**.
   - Heavy workflows (`ios-linux`, `android-e2e`) MUST check secret availability first and skip with a clear job notice rather than failing with cryptic shell errors when running on forks or unconfigured environments.
4. **Build-time Firebase guards:**
   - Android (`:composeApp`) skips the Google Services / Crashlytics Gradle plugins whenever `google-services.json` is absent.
   - iOS (`iosApp/iosApp/AppDelegate.swift`) guards Firebase imports with `#if canImport(FirebaseCore)` / `#if canImport(FirebaseMessaging)` and checks for `GoogleService-Info.plist` at runtime so Linux/`x86sim` builds compile and launch cleanly without Firebase secrets.

---

## 2. Consolidated Secrets Inventory

> **Sync Note:** Exact secret names for the `ios-linux` (DarwinKit / `x86sim`) and `android-e2e` workflows will be synchronized verbatim with `docs/ci-secrets.md` as soon as `ci`'s PR 2 (`ios-linux`) and PR 3 (`android-e2e`) open.

| Secret Name | Scope / Workflow | Purpose | Required for Light CI? | Status |
|---|---|---|---|---|
| *(None)* | `ci.yml` (`light-gate`, PR #1) | Wrapper validation, `ktlintCheck`, `:composeApp:assembleDebug`, `desktopTest`, iOS klib cross-compile | **No** (runs 100% on public inputs) | Active in PR #1 |
| `GOOGLE_SERVICES_JSON` | Android release / Firebase-enabled builds | Base64-encoded `google-services.json` written to `composeApp/google-services.json` at build time and scrubbed in `always()` | No | Planned (`ci` PR 3 / release) |
| `GOOGLE_SERVICE_INFO_PLIST` | iOS Firebase-enabled builds | Base64-encoded `GoogleService-Info.plist` injected into `iosApp/iosApp/` at build time and scrubbed in `always()` | No | Planned (`ci` PR 2 / `platform-ios`) |
| Apple SDK / DarwinKit / `x86sim` inputs *(exact names TBD from `docs/ci-secrets.md`)* | `ios-linux` heavy CI (`main` & `heavy-ci` PRs) | Unlocks licensed Apple SDK & `x86sim` simulator resources for DarwinKit `v1.1.10` (`setup-apple-sdk` + `xtool` + `ui-test-actions`) on `ubuntu-24.04` | No (gracefully skipped if unset) | Pending `ci` PR 2 (`docs/ci-secrets.md`) |
| Android Release Signing *(keystore, alias, passwords — TBD)* | Future release workflow | Play Store AAB/APK signing | No | Future release |
| Apple Distribution Signing *(cert P12, provisioning profile, ASC API key — TBD)* | Future release workflow | TestFlight / App Store distribution | No | Future release |

---

## 3. Non-Secret Public Identifiers (Safe in `Info.plist` / Config)

These identifiers are client-public by design (not secrets), though `Info.plist` should still keep them configurable via xcconfig/build settings:
- **API Base URL:** `ONVO_API_BASE_URL` (public production endpoint `https://api.onvo.me`)
- **Bundle ID:** `me.onvo.ONVO` (exact case)
- **URL Scheme:** `onvo` (`onvo://oauth/{provider}/callback`)
- **Meta / Facebook App ID (`ONVO_FB_APP_ID`):** Public client ID required by Instagram Stories pasteboard attribution (`source_application`); Instagram Stories handoff disables itself if unset.
- **Snapchat Client ID (`SCSDK_CLIENT_ID`):** Public client ID if Snapchat Creative Kit is enabled; falls back to system share sheet when unset.

---

## 4. Per-PR `"Secrets needed"` Audit Ledger

| PR # | Branch | Owner | Secrets Needed Declared | Verified Clean? |
|---|---|---|---|---|
| #1 | `module/ci-light-gate` | `ci` | None (`ci.yml` uses only public inputs) | Yes (`review-approved`) |
| #2 | `module/foundation-toolchain` | `foundation` | None | Yes |
| #3 | `module/feature-feed-presentation` | `feature-feed` | None | Yes |
| #4 | `module/shell-routes-and-backstack` | `shell` | None | Yes |
| #5 | `module/design-system-contract` | `design-system` | None | Yes |
| #6 | `module/core-data-media-upload` | `core-data` | None | Yes |
| #7 | `module/feature-settings-presentation-logic` | `feature-settings` | None | Yes |
| #8 | `module/core-data-domain-logic` | `core-data` | None | Yes |
| #9 | `module/shell-ios-framework-exports` | `shell` | None | Yes |
| #10 | `module/core-data-endpoints-contracts` | `core-data` | None | Yes |
| *(this PR)* | `module/reconciler-migration-docs` | `reconciler` | None | Yes |
