# HabitzTrackz — Project Audit

**Audit date:** 2026-12-08. **Baseline:** commit `1ea5912` (the project as imported, unchanged).
**Work branch:** `release/production-v1`. `main` still holds the baseline, so rolling back means `git checkout main`.

Severity scale:
- **Critical**: exploitable, causes data exposure, or makes a core flow impossible.
- **High**: a serious security or reliability defect, or a crash on supported devices.
- **Medium**: a correctness or operational gap.
- **Low**: a polish or documentation issue.

Status: ✅ fixed on this branch · ⏳ needs owner action · ⚠️ accepted or documented risk.

## 1. What exists

| Area | Stack | State at baseline |
|---|---|---|
| Android app | Kotlin 2.0, Compose/Material 3, Hilt, Room, DataStore, WorkManager, Glance, Biometric, Retrofit | Feature-complete for V1.0 scope; several security defects (below) |
| Backend | FastAPI + SQLAlchemy, PostgreSQL | Endpoints existed; authorization model broken; no migrations |
| Website | React 19 + Vite SPA | Pages existed; download link pointed at a non-existent local APK |
| CI/CD, hosting, release | none | No workflows, no signing key, no release process, no hosting |

The V1.0 feature modules were reviewed and kept, with no rewrites or removals:
- habit types and schedules
- streaks, calendar and heatmaps
- analytics and achievements
- journal and photos
- personal challenges
- widgets
- CSV export
- themes and settings

## 2. Findings

### Critical
| # | Finding | Status |
|---|---|---|
| C1 | **Cold-start biometric lock bypass.** The lock preference defaults to `false` until DataStore loads, and that default called `markUnlocked()`. Content was shown and the app stayed unlocked. | ✅ Unlock state now starts locked on every process start. The splash screen stays up until preferences load. Content is composed only after authentication. |
| C2 | **Backend authorization.** Anyone who knew a `participant_id` could submit progress for that participant, or remove them. Only the creator held a token. | ✅ Every member gets a random per-challenge token, stored hashed (SHA-256). Every mutating request is authorized by role. |
| C3 | **Update manager trust.** It accepted a blank pinned certificate and any download URL. | ✅ The certificate is pinned at build time. Downloads are restricted to the repository's GitHub Releases URL prefix. Before the installer opens, the app checks the SHA-256, package name, versionCode, minSdk and signer. |
| C4 | **Public download link** pointed at `/downloads/HabitzTrackz-v1.0.0.apk`, which did not exist. | ✅ The site reads `releases.json` published by the release pipeline and links only to GitHub Release assets. CI fails the build if a local or debug APK is referenced. |
| C5 | **Invite codes were guessable and enumerable.** They used 5 characters (about 25 bits), sat in plaintext in the URL path, and had no rate limit. | ✅ Codes are now `HTZ-XXXX-XXXX-XXXX` (about 59 bits), stored hashed and sent in the request body. Lookups are rate limited per IP. |

### High
| # | Finding | Status |
|---|---|---|
| H1 | `BIOMETRIC_STRONG \| DEVICE_CREDENTIAL` throws on API 28–29, so the app crashed when enabling the lock on Android 9–10. | ✅ The authenticator set now depends on the API level. |
| H2 | Backup restore wrote photo files using names from the backup, with no path sanitization (path traversal) and no remapping of restored paths. | ✅ File names are validated and checked against a canonical path. Images are sniffed for type. Sizes and counts are capped. Paths are remapped. |
| H3 | Auto-backups mirrored to an external folder were plaintext. | ✅ External copies are always encrypted. The password is required when the folder is chosen and is stored with Android Keystore protection. |
| H4 | Backup encryption: 120k PBKDF2 iterations and no binding of the header. | ✅ New format HTZENC2: 310k iterations, the prefix bound as AAD, 8-character minimum password. HTZENC1 backups can still be read. |
| H5 | The Retrofit base URL pointed at a non-existent domain, so social challenges could not work. | ✅ The URL is injected at build time (`habitz.socialApiBaseUrl`, https only). If it is absent, the feature reports that it is not configured. |
| H6 | Backend CORS defaulted to `*`. No HTTPS enforcement. Docs and OpenAPI were exposed in production. | ✅ CORS is off unless configured, and a production guard rejects `*` and http origins. Docs are disabled in production. HSTS and security headers are set. |
| H7 | No database migrations (`create_all` at import time). | ✅ Alembic with an initial migration. The CI checks upgrade, then `alembic check`, then a downgrade round-trip. |
| H8 | No rate limiting on any endpoint. | ✅ Sliding-window limits per IP and per bucket (create, invite lookup, join, default). |
| H9 | Progress rules not enforced: duplicate days, backdating, and future dates were all accepted. | ✅ One entry per participant per day (DB unique constraint). The day must be within [UTC today − 1, today + 1] and inside the challenge window, and cannot be earlier than the last submission. |
| H10 | Release signing: no key, no process, and debug builds could be mistaken for release builds. | ✅ An RSA-4096 release key was generated outside the repo. Signing happens only in CI from GitHub secrets. The pipeline refuses a key that does not match the pinned certificate. |
| H11 | Participant tokens stored in plaintext in Room. | ✅ Encrypted with an AES-256-GCM key in the Android Keystore. |
| H12 | *(Found in the final pre-merge review.)* Restore → **Replace** deleted all current data on one tap, with no second confirmation and no copy of the data it replaced. Restored photos could also overwrite an existing photo with the same file name. | ✅ Every restore (Merge or Replace) first saves a safety copy of the current data in app storage (newest 3 kept); if that fails, nothing is changed. Replace needs a second confirmation that lists what is deleted. **Undo last restore** brings the safety copy back. A restored photo never overwrites a different existing photo; it is saved under a new name. Covered by `BackupRestoreSafetyTest`. |

### Medium
| # | Finding | Status |
|---|---|---|
| M1 | No relock timeout. Widgets showed habit content while the app was locked or in the background. | ✅ Grace period options 0/30/60/300 s, default 30 s. Widgets show a generic "locked" view. `FLAG_SECURE` is now an optional "Block screenshots" setting, off by default (v1.1.1). |
| M2 | Ended challenges were never purged. | ✅ Challenges end on termination or at their end date, and results are purged 7 days later through throttled lazy maintenance. |
| M3 | No creator transfer. A creator leaving would orphan the challenge. | ✅ Added `transfer-creator`. The creator must transfer before leaving. |
| M4 | Backup import accepted arbitrarily large files. | ✅ 150 MB per file and 20 MB per photo. Item counts and structure are validated before any write. |
| M5 | Room schema v1 had no tested migration path for new social columns. | ✅ v2 with `MIGRATION_1_2`. An instrumented test checks that habits, records, journal and profile data are preserved. ⏳ It runs in CI on emulators. |
| M6 | Release R8 rules did not keep serialization models, so release builds could crash on JSON parsing. | ✅ Keep rules added. A local signed release build was verified. |
| M7 | Errors could echo user input, and logs recorded full paths. | ✅ Validation errors do not echo input. 500 responses are generic. Logs record the route template only. |
| M8 | No monitoring or backups for production. | ✅ Uptime workflow, daily encrypted `pg_dump` workflow, and Neon's restore window. |
| M9 | Mandatory-update semantics were missing. | ✅ The manifest supports `mandatory` and `min_supported_version_code`, and the UI shows them. |
| M10 | *(Found in the final pre-merge review.)* Pending join requesters could see the full leaderboard (display names and progress) before the creator approved them, so anyone holding an invite code could see who was in a challenge. | ✅ The leaderboard is returned only to approved participants. Pending and rejected requesters get the challenge summary and their own status; the app tells them the leaderboard appears after approval. Covered by `test_join_approval_flow`. |

### Low
| # | Finding | Status |
|---|---|---|
| L1 | Website contact used `support@habitztrackz.app`, a domain the project does not own. | ✅ Replaced with the GitHub Issues link. An optional email can be set through `VITE_SUPPORT_EMAIL`. |
| L2 | The privacy policy's effective date read "V1.0 Release", and it did not describe hosting, retention or rate limiting. | ✅ Rewritten. |
| L3 | Screenshots page uses illustrative CSS mock-ups, not real screenshots. | ⚠️ Labeled as illustrative. Replace with real screenshots when available. |
| L4 | `UserPreferencesRepository.socialServerBaseUrl` is unused. | ⚠️ Left in place (harmless). Remove in V1.1. |
| L5 | Docker compose used a hard-coded dev password and exposed ports on all interfaces. | ✅ Bound to 127.0.0.1 and documented as local only. |

## 3. Deliberately not done
- **No mandatory login, signup or cloud sync.** Personal data remains on the device.
- **No push notifications for updates.** Updates are found by checking a static manifest once per app launch (can be turned off) or on demand.
- **No AWS. Nothing purchased.** All hosting uses free tiers; see [PRODUCTION_ARCHITECTURE.md](PRODUCTION_ARCHITECTURE.md).

## 4. Open items needing the owner
See [PRODUCTION_DEPLOYMENT.md](PRODUCTION_DEPLOYMENT.md). In short:
- create the GitHub repository and push
- create the Neon, Render and Vercel projects
- add the GitHub secrets and variables
- push tag `v1.0.0`
- install on a physical phone and run the manual test list in [TESTING_REPORT.md](TESTING_REPORT.md)
