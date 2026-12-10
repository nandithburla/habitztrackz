# HabitzTrackz — GitHub Actions

| Workflow | File | Trigger | Deploys? |
|---|---|---|---|
| Android CI | `android-ci.yml` | PRs and pushes touching `android/**` | No |
| Backend CI/CD | `backend.yml` | PRs and pushes touching `backend/**` or `render.yaml`; manual | Render, on `main` only and after tests pass |
| Website CI/CD | `website.yml` | PRs and pushes touching `website/**`; manual; dispatched by release | Vercel, on `main` only and after checks pass |
| Release (signed APK) | `release.yml` | Push of tag `vMAJOR.MINOR.PATCH` | GitHub Release, plus website metadata |
| Production monitoring | `monitoring.yml` | Every 6 h; manual | No |
| Database backup | `db-backup.yml` | Daily 03:41 UTC; manual | No (encrypted artifact, 30 days) |

There is exactly one deployment path per target:
- Vercel's GitHub integration deploys `main` only (`ignoreCommand` in `website/vercel.json` skips other branches).
- Render's GitHub integration deploys `main` when `backend/` changes (`autoDeployTrigger: commit` in `render.yaml`).
- `main` only receives pull requests whose checks passed, so both deploy tested code. The workflows' deploy jobs then confirm the live version and run smoke checks.

## Android CI
**Job `build-and-test`** (JDK 17, Gradle wrapper validated):
1. `help`, to validate the configuration.
2. Compile main and androidTest Kotlin.
3. `testDebugUnitTest`.
4. `assembleDebug`.
5. `lintDebug` (report only).

It uploads test reports and the debug APK as a 14-day CI artifact. That APK is never published.

**Job `instrumented-tests`** runs on emulators at API 28 and API 34 (`reactivecircus/android-emulator-runner`). It runs `connectedDebugAndroidTest`, which includes the Room v1→v2 migration test.

## Backend CI/CD
**Job `test`** uses a PostgreSQL 18 service (the same major version as Neon):
1. `ruff check` and `ruff format --check`.
2. `alembic upgrade head`, then `alembic check` (no model drift).
3. Downgrade to base, then upgrade again.
4. `pytest` (27 tests).
5. Verify that the production configuration guard rejects unsafe settings.

**Job `deploy`** runs only on push to `main` or manual dispatch, and only after `test` passes:
1. If the optional `RENDER_DEPLOY_HOOK_URL` secret is set, POST to it (only needed when auto-deploy is off).
2. Wait (up to about 25 minutes) until `BACKEND_URL/health` reports this commit, or a live commit with identical `backend/` code, then check `/health/ready`.
3. Smoke checks: the API rejects unauthenticated access, docs are hidden, and plain HTTP is refused.

## Website CI/CD
**Job `build`**:
1. `npm ci`.
2. `npm run lint` (ESLint 9, zero warnings).
3. `npm run build`.
4. `npm run validate`. It checks for:
   - no APK files in the bundle
   - no local or debug APK links
   - no localhost references
   - no source maps
   - a valid `releases.json` with GitHub Release URLs only
   - Git auto-deploy disabled
   - required security headers present

**Job `deploy`**:
1. `vercel pull`, then `vercel build --prod`, then `vercel deploy --prebuilt --prod`.
2. Check that every route and `/releases.json` return 200 on `SITE_URL`.
3. Check that the HSTS header is present.

## Release
Triggered by `git push origin vX.Y.Z`:
1. The tag must equal `VERSION_NAME`. `android/release-notes/X.Y.Z.json` must exist. `RELEASE_CERT_SHA256` must be valid. `BACKEND_URL` must be https or empty.
2. Run the unit tests.
3. Decode the keystore into `$RUNNER_TEMP` with `umask 077`. **Refuse to continue** unless its certificate equals `RELEASE_CERT_SHA256`.
4. `assembleRelease` with the repository, certificate and backend URL properties.
5. Verify the APK:
   - `apksigner verify`: exactly one signer, matching the pinned certificate.
   - `aapt2` badging: package `com.habitztrackz.app` and the expected versionCode and versionName.
   - The APK is not debuggable.
6. `release_metadata.py` produces the SHA-256 file, `update-manifest.json`, `releases.json` and the release body. It fails if the versionCode does not increase or the certificate changed since the previous release.
7. `gh release create vX.Y.Z` with the APK, `.sha256` and `update-manifest.json`, marked as latest.
8. Download the live manifest and APK again and verify the version and SHA-256.
9. Commit `website/public/releases.json` to `main` and dispatch **Website CI/CD**. A push made with `GITHUB_TOKEN` does not trigger workflows, so the dispatch is explicit.
10. Always delete the keystore from the runner.

## Required repository settings
- Actions → Workflow permissions: keep **Read repository contents**. Each workflow declares its own `permissions:`; `release.yml` grants itself `contents: write` and `actions: write`.
- Optional: on the `production` environment, add required reviewers to approve each deploy and release.
- Recommended branch protection on `main`: require the Android CI, Backend `test` and Website `build` checks, and let `github-actions[bot]` push.

Secrets and variables are listed in [ENVIRONMENT_VARIABLES.md](ENVIRONMENT_VARIABLES.md).
