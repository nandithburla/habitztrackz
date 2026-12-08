# HabitzTrackz — In-App Update System

The update system has no server of its own and does not use push notifications. A static manifest is published as a GitHub Release asset, and the app checks it.

## Endpoints
| What | URL |
|---|---|
| Manifest (always the newest release) | `https://github.com/OWNER/REPO/releases/latest/download/update-manifest.json` |
| APK | `https://github.com/OWNER/REPO/releases/download/vX.Y.Z/HabitzTrackz-vX.Y.Z.apk` |
| Backend alias (optional) | `GET /api/v1/updates/latest` returns a 307 redirect to the manifest above |

`OWNER/REPO` and the pinned certificate are compiled into the release build (`BuildConfig.UPDATE_MANIFEST_URL`, `UPDATE_APK_URL_PREFIX`, `RELEASE_CERT_SHA256`). The manifest cannot redirect the app to any other download host.

## Manifest format (schema_version 1)
```json
{
  "schema_version": 1,
  "application_id": "com.habitztrackz.app",
  "min_supported_version_code": 0,
  "latest": {
    "version_name": "1.0.1",
    "version_code": 1000001,
    "release_date": "2027-01-10",
    "apk_url": "https://github.com/OWNER/REPO/releases/download/v1.0.1/HabitzTrackz-v1.0.1.apk",
    "apk_size_bytes": 9876543,
    "sha256": "<64 hex>",
    "signing_cert_sha256": "<64 hex, must equal the pinned certificate>",
    "min_sdk": 28,
    "mandatory": false,
    "notes": { "summary": "…", "whats_new": [], "bug_fixes": [], "security": [] }
  },
  "releases": [ /* newest first, max 50, same shape as latest */ ]
}
```
`.github/scripts/release_metadata.py` generates this file; never edit it by hand. Release notes come from `android/release-notes/X.Y.Z.json`, which may also set `"mandatory": true` and `"min_supported_version_code"`.

## Behavior
| Situation | What the app does |
|---|---|
| App launch | Runs once per process, only after unlock and onboarding. It confirms any pending install, then checks quietly if "Check on startup" is on (the default). Network errors are never shown at startup. |
| Manual check | *Settings › About & updates › Check now*. Shows a spinner, then one of: up to date, update available, not compatible, or a friendly error. |
| Duplicate dialogs | The prompt is shown at most once per session. Dismissing it ("Later") records that versionCode, so it is not offered again until a newer version is published. |
| Optional update | Dialog with release notes, size and date. Buttons: Update / Later. |
| Mandatory update | Used when `mandatory` is true or the installed versionCode is below `min_supported_version_code`. The dialog is marked *Required update*. "Not now" applies to this session only, so the app is never bricked offline. |
| Incompatible device | Shown as "requires Android API N"; no download is offered. |
| Release notes | Summary, What's new, Bug fixes and Security sections. *About & updates* also lists the release history. |

## Download and verification
1. Download to `cacheDir/apk_updates/<versionCode>.apk.part`. Uses HTTP Range, so it can resume after network loss. The download can be cancelled, and redirects must stay on HTTPS.
2. Verification. Any failure deletes the file:
   - the size equals `apk_size_bytes`
   - the SHA-256 equals the manifest value
   - `getPackageArchiveInfo` gives package `com.habitztrackz.app`, a versionCode equal to the manifest's and greater than the installed one, and a minSdk that fits the device
   - the APK signer set equals the pinned certificate **and** equals the signer of the installed app
3. If needed, the app asks the user for *Install unknown apps* permission and returns to the dialog afterwards.
4. Install uses a `PackageInstaller` session with `STATUS_PENDING_USER_ACTION`. **Android always shows its own confirmation.** There is no silent install. The result reaches the app through a non-exported receiver (`UpdateInstallReceiver`).
5. After the update, the next launch compares the installed versionCode with the pending one. It shows "Updated to X" or reports a failure, then cleans up the cached APKs.

## Data preservation across upgrades
- Same package and same signing key, so Android performs an in-place upgrade and app data is kept.
- Room migrations are explicit (`MIGRATION_1_2`) with no destructive fallback. The migration test checks that habits, records, journal and profile data survive.
- DataStore keys are only ever added, never renamed.
- Recommended practice: the app keeps automatic local backups. Before a risky schema change, ship it in a release whose notes ask users to export a backup.

## Versioning
- `android/version.properties` holds `VERSION_NAME=MAJOR.MINOR.PATCH`, which is the only value you edit.
- `versionCode = MAJOR*1,000,000 + MINOR*1,000 + PATCH`. For example, 1.0.0 is 1000000 and 1.2.3 is 1002003. It increases strictly, and the release pipeline refuses a versionCode that is not greater than the last published one.
- The tag `vX.Y.Z` must equal `VERSION_NAME`.

## Failure modes
| Failure | Result |
|---|---|
| Manifest unreachable | Startup: silent. Manual check: "Couldn't reach the update server". |
| Manifest for another app, wrong schema, untrusted URL, wrong certificate, or bad hash format | Rejected with a reason and never cached. |
| Tampered or substituted APK | Hash or signer mismatch: deleted, error shown, no install. |
| Build without a pinned certificate or repository (local debug) | "Update checks are not configured in this build". The check is disabled. |
