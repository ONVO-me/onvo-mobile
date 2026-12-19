# CI Secrets & Public-Repository Safety

`ONVO-me/onvo-mobile` is a **public** repository. Licensed Apple SDK / Xcode inputs, simulator system resources, Firebase configs containing API keys, signing keystores/certificates, and test credentials must **never** be committed to git, cached in GitHub Actions caches, uploaded as workflow artifacts, or printed to logs.

When a required secret for a heavy job (such as `ios-linux`) is not configured — or on fork pull requests where Actions withholds secrets — the workflow **skips that job with a clear notice** rather than failing.

---

## 1. Apple-on-Linux Build & `x86sim` Simulator (`ios-linux.yml`)

The `ios-linux` workflow builds the iOS app (`ComposeApp` + `iosApp` Swift host via `darwinkit` / `xtool`) and executes it headlessly in `x86sim` on `ubuntu-24.04`. It supports two provisioning modes; configure **either Mode A (recommended) or Mode B**.

### Mode A — Encrypted Private GHCR Store (Recommended)

Stores an `age`-encrypted `apple-inputs.zip.age` bundle (containing `manifest.json`, `xcode-sdk-input.tar.zst`, `sdk.sha256`, `XcodeSystemResources.pkg`, and `package.sha256`) in a private GHCR OCI package, matching the `passvault` Apple-on-Linux pipeline.

| Secret Name | Required | Format / Description |
| --- | --- | --- |
| `APPLE_INPUTS_REF` | Yes (Mode A) | Private GHCR OCI digest reference, e.g. `ghcr.io/<owner>/<private-pkg>@sha256:<64-hex>`. |
| `APPLE_INPUTS_AGE_IDENTITY` | Yes (Mode A) | `age` private identity (`AGE-SECRET-KEY-1...`) that decrypts `apple-inputs.zip.age`. |
| `APPLE_INPUTS_GHCR_TOKEN` | Optional | Fine-grained PAT / token with `read:packages` if the private GHCR package lives outside this repo's `GITHUB_TOKEN` scope. Defaults to `github.token`. |
| `APPLE_INPUTS_CIPHERTEXT_SHA256` | Optional | Expected SHA-256 hex digest of `apple-inputs.zip.age` for extra integrity pinning. |
| `APPLE_INPUTS_SDK_SHA256` | Optional | Expected SHA-256 hex digest of `xcode-sdk-input.tar.zst`. |
| `APPLE_INPUTS_PACKAGE_SHA256` | Optional | Expected SHA-256 hex digest of `XcodeSystemResources.pkg`. |

### Mode B — Direct Private HTTPS URLs

Alternative when hosting the two licensed archives in a private object store (e.g. authenticated or presigned URLs):

| Secret Name | Required | Format / Description |
| --- | --- | --- |
| `APPLE_XCODE_SDK_URL` | Yes (Mode B) | HTTPS URL to `xcode-sdk-input.tar.zst` (an `Xcode.app`-rooted SDK/toolchain archive). |
| `APPLE_SYSTEM_RESOURCES_URL` | Yes (Mode B) | HTTPS URL to `XcodeSystemResources.pkg` for `x86sim`. |
| `APPLE_INPUTS_SDK_SHA256` | Optional | Expected SHA-256 hex digest of `xcode-sdk-input.tar.zst`. |
| `APPLE_INPUTS_PACKAGE_SHA256` | Optional | Expected SHA-256 hex digest of `XcodeSystemResources.pkg`. |

### Public-Repo Scrubbing Guarantees

- Apple inputs are unpacked only under runner-private temp directories (`$RUNNER_TEMP/apple-inputs`, `$APPLE_LINUX_ROOT`, `/mnt/x86sim`) with `umask 077`.
- `xcode-sdk-input.tar.zst` and `XcodeSystemResources.pkg` are deleted immediately after `setup-apple-sdk` and `x86sim ctl xip applesim` extract them.
- `actions/cache` keys **never** include Apple SDKs, toolchains, or simulator resources — only public SHA-256-verified tools (`age`, `oras`, `actool`, `kotlin-linux-apple`, public Konan archives).
- `scripts/ci/apple-linux/scrub-apple-inputs.sh` runs in `if: always()` to stop `x86sim`, delete all Apple inputs, simulator data, Swift SDK bundles, injected plists, and E2E session tokens, and restore `kernel.apparmor_restrict_unprivileged_userns=1`.
- Uploaded artifacts contain **only** sanitized JUnit XML, `evidence.json`, UI screenshots (`*.png`), and non-secret Mach-O verification summaries.

---

## 2. Firebase Configuration (Optional in CI)

Light CI (`ci.yml`) and E2E workflows run cleanly **without** Firebase config files:
- `:composeApp` skips the Google Services and Crashlytics Gradle plugins when `composeApp/src/androidMain/google-services.json` is absent.
- `iosApp/iosApp/AppDelegate.swift` guards Firebase with `#if canImport(FirebaseCore)` and a runtime `GoogleService-Info.plist` presence check.

Provide these secrets when exercising push/Crashlytics or building release artifacts:

| Secret Name | Workflows | Format / Description |
| --- | --- | --- |
| `GOOGLE_SERVICES_JSON` | `android-e2e.yml`, release | Base64-encoded `google-services.json` decoded to `composeApp/src/androidMain/google-services.json` and scrubbed in `if: always()`. |
| `GOOGLE_SERVICE_INFO_PLIST` | `ios-linux.yml`, release | Base64-encoded `GoogleService-Info.plist` decoded to `iosApp/iosApp/GoogleService-Info.plist` and scrubbed in `if: always()`. |

---

## 3. E2E Demo / Test Account Credentials (Optional)

By default, `e2e/scenarios.py` verifies the auth screen and enters demo/guest navigation when available. To also test signed-in flows against a staging/demo account in `ios-linux.yml` or `android-e2e.yml`:

| Secret Name | Workflows | Format / Description |
| --- | --- | --- |
| `ONVO_E2E_IDENTIFIER` | `ios-linux.yml`, `android-e2e.yml` | Disposable test account username or email (optional). |
| `ONVO_E2E_PASSWORD` | `ios-linux.yml`, `android-e2e.yml` | Disposable test account password (optional; masked, never logged). |

---

## 4. Release Signing & Store Distribution (Reserved for Release Workflows)

Not read by PR/light CI or E2E workflows today; documented here so release automation uses consistent names:

### Android Release Signing & Google Play

| Secret Name | Format / Description |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded upload keystore (`.jks` / `.p12`). |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password. |
| `ANDROID_KEY_ALIAS` | Upload key alias. |
| `ANDROID_KEY_PASSWORD` | Upload key password. |
| `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` | Base64-encoded Google Play Developer API service account JSON. |

### iOS Release Signing & App Store Connect (via `rcodesign` on Linux)

| Secret Name | Format / Description |
| --- | --- |
| `APPLE_SIGNING_P12_BASE64` | Base64-encoded Apple Distribution certificate (`.p12`). |
| `APPLE_SIGNING_P12_PASSWORD` | Password protecting the `.p12` archive. |
| `APPLE_PROVISIONING_PROFILE_BASE64` | Base64-encoded App Store / TestFlight `.mobileprovision` profile. |
| `ASC_API_KEY_ID` | App Store Connect API Key ID. |
| `ASC_API_ISSUER_ID` | App Store Connect Issuer UUID. |
| `ASC_API_KEY_P8_BASE64` | Base64-encoded App Store Connect `.p8` private key. |
