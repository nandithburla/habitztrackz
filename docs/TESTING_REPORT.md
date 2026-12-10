# HabitzTrackz — Testing Report

**Date:** 2026-12-08. **Branch:** `release/production-v1`. **Machine:** Windows 11, JDK 17, Android SDK build-tools 35.0.0, Python 3.12, Node 20+.

Legend: ✅ verified (locally or in GitHub Actions on PR #1) · ❓ **unverified**, needs a device or the live service.

GitHub Actions results are from PR #1 (https://github.com/nandithburla/habitztrackz/pull/1), Android CI run #2 on commit `e784801`.

## Automated tests
| Suite | Result |
|---|---|
| Backend `ruff check` and `ruff format --check` | ✅ clean |
| Backend `pytest`: 27 tests, run through real Alembic migrations on SQLite | ✅ 27 passed |
| Backend tests and migration round-trip on **PostgreSQL 18** (Neon's version) | ✅ GitHub Actions (`backend.yml`): ruff, Alembic upgrade, check, downgrade and upgrade, pytest |
| Android unit tests (`testDebugUnitTest`): 24 tests | ✅ 24 passed. HabitzCoreEnginesTest 9, UpdatePolicyTest 9, SecurityTest 6 |
| Android instrumented tests compile (`compileDebugAndroidTestKotlin`) | ✅ |
| Instrumented tests on emulators API 28 and 34 (Room migration, database, restore safety) | ✅ GitHub Actions Android CI #5 (commit `f39c275`): `connectedDebugAndroidTest`, all 5 tests including `BackupRestoreSafetyTest`, passed on the API 28 (Android 9) emulator and on the API 34 (Android 14) emulator |
| Android lint | ✅ 0 errors after the explicit POST_NOTIFICATIONS check (CI run #2 had flagged 2 `MissingPermission` errors). 104 warnings are not blocking |
| Website ESLint (zero warnings), Vite build, bundle validation | ✅ |
| `release_metadata.py`: first release, valid upgrade (history kept), same versionCode refused, changed certificate refused | ✅ |
| Android CI, Backend CI and Website CI on GitHub | ✅ all jobs passed on the PR. Deploy jobs were skipped, as designed, because they run only on `main` |
| Release, monitoring and db-backup workflows | ❓ have not run yet. They need a tag or the production secrets |

### What the backend tests cover (25 in `test_challenges.py`, 2 in `test_config.py`)
- Health and readiness endpoints, the update-manifest redirect, and security headers (strict on the API; the development-only docs page may load Swagger UI).
- Create returns credentials while storing only hashes. Create validation. Validation errors do not echo input.
- Token authorization:
  - detail requires a valid token
  - one challenge's token does not work on another
- Join flows: approval, rejection, invalid invite codes, a pending requester withdrawing. A pending requester sees no leaderboard.
- Progress:
  - one entry per day, and the leaderboard
  - backdated, future and out-of-range days are rejected
  - a day earlier than the last submission is rejected
  - a day before the challenge start is rejected
- Removal and leaving. Creator transfer.
- Termination freezes results and sets retention. Expiry and the 7-day purge, including maintenance with no requests coming in.
- Rate limiting on invite lookup and on create.
- The API schema has no private habit fields.
- Production configuration guard (2 tests).

### What the Android unit tests cover (24)
- `HabitzCoreEnginesTest` (9): streak, completion and schedule engines.
- `UpdatePolicyTest` (9):
  - up to date when the version is the same or older
  - an optional update prompts once, then respects "Later"
  - mandatory when below the minimum supported version or flagged
  - rejects untrusted or malformed releases
  - rejects a manifest for another app or schema
  - incompatible when the device is too old
  - the certificate fingerprint ignores case and colons
  - parses the manifest the release workflow publishes
  - history is sorted and de-duplicated
- `SecurityTest` (6):
  - backup encryption round-trips and uses a random salt
  - a wrong password or tampering is rejected
  - short passwords and garbage are rejected
  - relock honors the grace period and fails closed
  - restored photo names are sanitized
  - only real image bytes are restored

### What the Android instrumented tests cover (5, run on the API 28 and API 34 emulators)
- `HabitzDatabaseInstrumentedTest` (1): a habit and its record persist in Room.
- `HabitzMigrationTest` (1): Room v1→v2 keeps existing data.
- `BackupRestoreSafetyTest` (3):
  - Replace saves a safety copy first, and restoring that copy ("Undo last restore") brings the old data back
  - only the newest 3 safety copies are kept, and no half-written copy is left behind
  - a restored photo never overwrites a different existing photo with the same name, and the journal points at the renamed file

## Build verification
| Check | Result |
|---|---|
| `assembleDebug` | ✅ |
| `assembleRelease` signed with the real release key (local, placeholder repository, **not distributed**) | ✅ R8 build succeeded |
| `apksigner verify --min-sdk-version 28` | ✅ v3 verified, 1 signer, SHA-256 `cc1283dd…354f8e` matches the pinned value |
| `aapt2 dump badging` | ✅ `com.habitztrackz.app`, versionCode 1000000, versionName 1.0.0, not debuggable |
| R8 mapping keeps the serialization models | ✅ checked in `mapping.txt` |

## Website (local preview)
| Check | Result |
|---|---|
| Download page with sample release data: version, date, size, min Android, SHA-256, certificate fingerprint, GitHub Release link | ✅ rendered in the browser, no console errors |
| Release Notes rendered from `releases.json` | ✅ |
| Empty state ("No public release yet") with the placeholder `releases.json` | ✅ build validated |
| Security headers on the live Vercel domain | ❓ checked by `website.yml` after the first deploy |

## Manual and device tests: ❓ UNVERIFIED (no Android device or emulator on this machine)
Run these on a physical phone, ideally one on Android 9/10 and one on Android 14/15, with the first CI-signed v1.0.0.

| # | Test | Expected |
|---|---|---|
| D1 | Fresh install, onboarding, create one habit of each of the five types | All five work; data persists after a force-stop |
| D2 | Schedules (daily, weekdays, weekly target, interval, specific dates). Edit a schedule | Streaks and history follow the schedule version |
| D3 | Calendar, heatmaps, analytics, achievements, CSV export | Correct numbers; CSV opens in a spreadsheet |
| D4 | Journal with a photo, mood and tags | Saved; photo compressed |
| D5 | Enable the biometric lock. Cold start | The lock appears before any content. A screenshot works. With "Block screenshots" on, the Recents thumbnail is blank and a screenshot is blocked |
| D6 | Lock grace 30 s: background for 10 s, then 40 s | No relock at 10 s; relock at 40 s |
| D7 | Lock on Android 9/10 with PIN only (no fingerprint) | The PIN prompt works; no crash (fix H1) |
| D8 | Widgets while locked or backgrounded | Generic locked view only |
| D9 | Manual encrypted export, wipe app data, import | Everything restored, photos included. A wrong password is rejected |
| D10 | Choose an external backup folder | A password is required; the file in the folder is encrypted (`HTZENC2:`) |
| D11 | Import a crafted backup with `../` photo names or a huge file | Rejected; nothing written |
| D12 | Social: create on phone A, preview and join on phone B, approve, submit progress, view the leaderboard, transfer creator, leave, terminate | All work. A second same-day submission is rejected politely |
| D13 | Social while Render is cold (after 15 min idle) | First request is slow (~1 min) but succeeds; the UI does not hang |
| D14 | Settings › About & updates › Check now on v1.0.0 | "You're up to date"; certificate shown |
| D15 | Publish v1.0.1. On a v1.0.0 phone: startup prompt, then Update | Download, verification, Android install confirmation, then "Updated to v1.0.1". **All data kept** |
| D16 | Turn on airplane mode mid-download, then reconnect and retry | Download resumes |
| D17 | Install a debug build next to a release build | Both installed (different package); the debug build never updates the release |
| D18 | Reminders and notifications across a reboot | Rescheduled. Lock-screen privacy respected |

## Production checks: ❓ UNVERIFIED (nothing is deployed yet)
The pipelines verify these automatically. Each is confirmed only after it runs against the real URLs:
- `/health/ready` returns 200 with `"database":"ok"`
- docs return 404
- plain HTTP is refused
- all website routes return 200
- HSTS is present
- the release manifest and APK SHA-256 match after publishing

Steps: [PRODUCTION_DEPLOYMENT.md §8](PRODUCTION_DEPLOYMENT.md).
