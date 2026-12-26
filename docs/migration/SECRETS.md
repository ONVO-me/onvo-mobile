# ONVO Mobile — Secrets & Sensitive Inputs Registry

`https://github.com/ONVO-me/onvo-mobile` is a **public repository**. This document is synchronized verbatim with `docs/ci-secrets.md` (merged in PR #19) and audits `"Secrets needed"` across every merged migration PR (**PRs #1–#45**).

---

## 1. Non-Negotiable Public Repo Safety Rules

1. **Never commit credentials or licensed platform blobs:** No `GoogleService-Info.plist`, `google-services.json`, Firebase Admin JSON (`firebase.json`), API keys, OAuth client secrets, `.env` files, Android keystores, Apple signing certificates/provisioning profiles, or licensed Apple SDKs/Xcode toolchains/simulator resources in Git.
2. **Never cache, log, or upload sensitive inputs as artifacts:**
   - Apple inputs unpack only under runner-private temp paths (`$RUNNER_TEMP/apple-inputs`, `$APPLE_LINUX_ROOT`, `/mnt/x86sim`) with `umask 077` and are deleted immediately after extraction (`setup-apple-sdk` / `x86sim ctl xip applesim`).
   - `actions/cache` keys **never** include Apple SDKs, toolchains, or simulator resources — only public SHA-256-verified tools (`age`, `oras`, `actool`, `kotlin-linux-apple`, public Konan archives).
   - `scripts/ci/apple-linux/scrub-apple-inputs.sh` runs in `if: always()` to stop `x86sim`, delete all Apple inputs, simulator data, Swift SDK bundles, injected plists, and E2E session tokens, and restore `kernel.apparmor_restrict_unprivileged_userns=1`.
   - Uploaded artifacts contain **only** sanitized JUnit XML, `evidence.json`, UI screenshots (`*.png`), debug APKs, lint HTML, and non-secret Mach-O verification summaries.
3. **Graceful skip when optional heavy secrets are absent:**
   - Light CI (`ci.yml`) succeeds with **zero secrets**.
   - Heavy `ios-linux.yml` skips cleanly with a notice when required Apple input secrets are unset or withheld on fork PRs.
4. **Build-time Firebase guards:**
   - Android (`:composeApp`) skips Google Services and Crashlytics plugins when `composeApp/src/androidMain/google-services.json` is absent.
   - iOS (`iosApp/iosApp/AppDelegate.swift`, PR #25) guards Firebase with `#if canImport(FirebaseCore)` / `#if canImport(FirebaseMessaging)` and a runtime `GoogleService-Info.plist` presence check.

---

## 2. Consolidated GitHub Actions Secrets Inventory (Synced with `docs/ci-secrets.md`)

### 2.1 Apple-on-Linux Build & `x86sim` Simulator (`ios-linux.yml`)

Configure **either Mode A (recommended) or Mode B**:

#### Mode A — Encrypted Private GHCR Store (Active & Verified)

Non-secret encrypted store metadata (`APPLE_INPUTS_REF` and SHA-256 digests) is pinned in `ci/apple-linux/inputs.lock` (`ghcr.io/apdelrahman1911/onvo-apple-inputs-vault`, Xcode 26.6, verified HTTP 401 anonymous-denied), so only the decryption identity and package-read token live in GitHub Actions Secrets:

| Secret Name | Required | Format / Description |
|---|---|---|
| `APPLE_INPUTS_AGE_IDENTITY` | Yes (Mode A) | `age` v1.4.0 private identity (`AGE-SECRET-KEY-PQ-1...` / `AGE-SECRET-KEY-1...`) matching `ci/apple-linux/age-recipient.txt`. Configured on `ONVO-me/onvo-mobile` & `Apdelrahman1911/onvo-mobile`. |
| `APPLE_INPUTS_GHCR_TOKEN` | Yes (cross-owner) | PAT with `read:packages` for pulling `ghcr.io/apdelrahman1911/onvo-apple-inputs-vault` from org/mirror repos (defaults to `github.token` when unset). Configured on `ONVO-me/onvo-mobile` & `Apdelrahman1911/onvo-mobile`. |
| `APPLE_INPUTS_REF` | Optional override | Overrides `ci/apple-linux/inputs.lock` (`ghcr.io/<owner>/<private-pkg>@sha256:<64-hex>`). |
| `APPLE_INPUTS_CIPHERTEXT_SHA256` | Optional override | Overrides `ci/apple-linux/inputs.lock` expected SHA-256 of `apple-inputs.zip.age`. |
| `APPLE_INPUTS_SDK_SHA256` | Optional override | Overrides `ci/apple-linux/inputs.lock` expected SHA-256 of `xcode-sdk-input.tar.zst`. |
| `APPLE_INPUTS_PACKAGE_SHA256` | Optional override | Overrides `ci/apple-linux/inputs.lock` expected SHA-256 of `XcodeSystemResources.pkg`. |

#### Mode B — Direct Private HTTPS URLs

| Secret Name | Required | Format / Description |
|---|---|---|
| `APPLE_XCODE_SDK_URL` | Yes (Mode B) | HTTPS URL to `xcode-sdk-input.tar.zst` (`Xcode.app`-rooted SDK/toolchain archive). |
| `APPLE_SYSTEM_RESOURCES_URL` | Yes (Mode B) | HTTPS URL to `XcodeSystemResources.pkg` for `x86sim`. |
| `APPLE_INPUTS_SDK_SHA256` | Optional | Expected SHA-256 hex digest of `xcode-sdk-input.tar.zst`. |
| `APPLE_INPUTS_PACKAGE_SHA256` | Optional | Expected SHA-256 hex digest of `XcodeSystemResources.pkg`. |

### 2.2 Firebase Configuration (Optional in CI)

| Secret Name | Workflows | Format / Description |
|---|---|---|
| `GOOGLE_SERVICES_JSON` | `android-e2e.yml`, release | Base64-encoded `google-services.json` decoded to `composeApp/src/androidMain/google-services.json` and scrubbed in `if: always()`. |
| `GOOGLE_SERVICE_INFO_PLIST` | `ios-linux.yml`, release | Base64-encoded `GoogleService-Info.plist` (`me.onvo.ONVO`, Firebase project `onvo-33de2`) decoded to `iosApp/iosApp/GoogleService-Info.plist` and scrubbed in `if: always()`. |

### 2.3 E2E Test Account Credentials (Optional — Not Required for DemoMode)

By default, the two-phase E2E harness (PR #37) verifies Auth on cold launch and relaunches in debug-only DemoMode (`DemoModeEngine`, PR #35) with zero real credentials. Optional staging/demo credentials remain supported:

| Secret Name | Workflows | Format / Description |
|---|---|---|
| `ONVO_E2E_IDENTIFIER` | `ios-linux.yml`, `android-e2e.yml` | Disposable test account username or email (optional). |
| `ONVO_E2E_PASSWORD` | `ios-linux.yml`, `android-e2e.yml` | Disposable test account password (optional; masked, never logged). |

### 2.4 Release Signing & Store Distribution (Reserved for Release Workflows)

Not read by PR/light CI or E2E workflows today:

| Platform | Secret Names |
|---|---|
| **Android / Google Play** | `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` |
| **iOS / App Store Connect (`rcodesign` on Linux)** | `APPLE_SIGNING_P12_BASE64`, `APPLE_SIGNING_P12_PASSWORD`, `APPLE_PROVISIONING_PROFILE_BASE64`, `ASC_API_KEY_ID`, `ASC_API_ISSUER_ID`, `ASC_API_KEY_P8_BASE64` |

---

## 3. Non-Secret Public Client Identifiers (Safe in `Info.plist` / Build Config)

- **API Base URL:** `ONVO_API_BASE_URL` (`https://api.onvo.me`)
- **Bundle ID:** `me.onvo.ONVO` (exact case)
- **URL Scheme:** `onvo` (`onvo://oauth/{provider}/callback`)
- **Meta / Facebook App ID (`ONVO_FB_APP_ID`):** Optional public client ID for Instagram Stories pasteboard attribution (`source_application`); IG Stories handoff disables cleanly when unset.
- **Snapchat Client ID (`SCSDK_CLIENT_ID`):** Optional public client ID; falls back to system share sheet when unset.

---

## 4. Per-PR `"Secrets needed"` Audit Ledger (PRs #1–#45 — All Merged)

| PR(s) | Owner(s) | Status | Secrets Needed Declared | Clean? |
|---|---|---|---|---|
| #1, #29, #42 | `ci` | **MERGED** | None (`ci.yml` runs 100% on public inputs, incl. strict `ios-klib`) | Yes |
| #19 | `ci` | **MERGED** | Mode A / Mode B Apple inputs + optional `GOOGLE_SERVICE_INFO_PLIST`, `ONVO_E2E_*` (graceful skip + `if: always()` scrub) | Yes |
| #23 | `ci` | **MERGED** | Optional `GOOGLE_SERVICES_JSON`, `ONVO_E2E_*` (runs cleanly without them) | Yes |
| #37 | `ci` | **MERGED** | None (debug-only DemoMode fixtures) | Yes |
| #2, #21, #26 | `foundation` | **MERGED** | None | Yes |
| #6, #8, #10, #27, #31, #35 | `core-data` | **MERGED** | None | Yes |
| #25 | `platform-ios` | **MERGED** | `GOOGLE_SERVICE_INFO_PLIST` (CI-only, never committed); optional public `ONVO_FB_APP_ID` / `SCSDK_CLIENT_ID` | Yes |
| #5, #18, #36 | `design-system` | **MERGED** | None | Yes |
| #4, #9, #12, #30, #39, #40, #41 | `shell` | **MERGED** | None | Yes |
| #3, #13, #20, #22, #24, #33, #45 | `feature-feed` | **MERGED** | None | Yes |
| #15, #16, #44 | `feature-profile-stories` | **MERGED** | None | Yes |
| #11, #28, #32, #43 | `feature-messaging` | **MERGED** | None | Yes |
| #7, #34 | `feature-settings` | **MERGED** | None | Yes |
| #14 | `share-cards` | **MERGED** | None (reads `ONVO_FB_APP_ID` via `:platform`) | Yes |
| #17, #38 | `reconciler` | **MERGED** | None | Yes |
| #47 | `onvo-4.0` | **MERGED** | None in repo (YouTube Data API key scrubbed; uses existing Mode A Apple inputs + optional Firebase/QA E2E secrets) | Yes |

---

## 5. Remaining Release-Only Secrets & Asset-Rights Checklist (ONVO 4.0)

Before cutting App Store / Google Play production builds from `main`:
1. **Firebase Configs (CI/release injection only — never commit):** `GoogleService-Info.plist` (`GOOGLE_SERVICE_INFO_PLIST`) for `me.onvo.ONVO` and `google-services.json` (`GOOGLE_SERVICES_JSON`) for Android push/Crashlytics.
2. **Store Signing & Distribution:** Configure `ANDROID_KEYSTORE_*`, `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`, `APPLE_SIGNING_P12_*`, `APPLE_PROVISIONING_PROFILE_BASE64`, and `ASC_API_KEY_*` in release environments.
3. **Store Subscriptions Configuration:** Ensure App Store Connect subscription group products (`Plus` / `Creator`) and Google Play Console subscription product `onvo_plus` (`monthly` / `annual` base plans) are active and linked to `/v3/subscriptions/{apple,google}` webhook/verification keys.
4. **Optional External API Keys:** Supply YouTube Data API key via release build config if catalog YouTube search is enabled (scrubbed from public source).
5. **Recommended QA Hygiene:** Rotate the disposable `ONVO_E2E_PASSWORD` secret as defense-in-depth (all artifacts from early draft run `51944376178` were immediately deleted via GitHub API and `live_suite.py` now enforces strict `PasswordStep` guards and editable-field redaction).
6. **Font Licensing & Asset Rights:** Confirm commercial mobile redistribution licenses for bundled `Gellix` and `SF Arabic` fonts (flagged in upstream ONVO 4.0 `REMAINING.md`) prior to store submission.
