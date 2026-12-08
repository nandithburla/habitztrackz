# HabitzTrackz — Production Deployment (step by step)

Everything that can be prepared in code is already on branch `release/production-v1`. The steps below need **your** accounts, so only you can do them. They are all free tiers: no card or payment is needed for Render Free, Neon Free, Vercel Hobby, or a public GitHub repository.

> Deployment status: **nothing is deployed yet.** A component counts as live only after it is checked on its real production URL (step 8).

## 0. Prerequisites (once)
- Install the GitHub CLI and sign in:
  ```powershell
  winget install GitHub.cli
  ```
  ```powershell
  gh auth login
  ```
- Your release signing material is in `%USERPROFILE%\.habitztrackz-release\`:
  - `habitztrackz-release.jks`: the keystore. Back it up now to two offline places, for example a USB drive and a password manager attachment.
  - `habitztrackz-release.jks.base64`: the same keystore, base64-encoded, ready to paste as a secret.
  - `RELEASE_SIGNING_SECRETS.txt`: the passwords. Store them in your password manager, then delete this file.
  - `release-cert-sha256.txt`: the public certificate fingerprint. This one is not secret.

## 1. GitHub repository
1. Create an empty **public** repository, for example `habitztrackz`. Public is required for anonymous release downloads; see PRODUCTION_ARCHITECTURE.md for a private-source alternative.
2. Push both branches from the project folder:
   ```powershell
   git remote add origin https://github.com/<you>/habitztrackz.git
   ```
   ```powershell
   git push -u origin main release/production-v1
   ```
3. Open a pull request from `release/production-v1` to `main`. Wait for **Android CI**, **Backend CI/CD** and **Website CI/CD** to pass, then merge.
4. Settings → Actions → General → Workflow permissions: choose **Read and write**. The release workflow needs this to commit `website/public/releases.json`. If you protect `main`, allow `github-actions[bot]` to bypass, or the website metadata step will fail.

## 2. Neon (database)
1. Sign in at https://neon.com → **New project**. Use name `habitztrackz`, **Postgres 17**, and the region closest to your Render region. Use database name `habitztrackz`.
2. Dashboard → **Connect** → turn *Connection pooling* **off** → copy the connection string. It ends with `?sslmode=require`.
3. Optional but recommended: create a read-only role for backups, then copy its connection string as well.

## 3. Render (API)
1. Sign in at https://render.com and connect GitHub.
2. **New → Blueprint** and pick your repository. Render reads `render.yaml`, which defines one free web service, `habitztrackz-api`.
3. When prompted, set:
   - `DATABASE_URL`: the Neon string from step 2.
   - `UPDATE_MANIFEST_URL`: `https://github.com/<you>/habitztrackz/releases/latest/download/update-manifest.json`
4. Apply. The first deploy runs `alembic upgrade head` and then starts uvicorn.
5. Service → **Settings → Deploy Hook** → copy the URL. It is a secret.
6. Note the service URL, for example `https://habitztrackz-api.onrender.com`.
7. Check `https://<service>.onrender.com/health/ready`. It should return `{"status":"ok","database":"ok","migration":"0001_initial"}`.

## 4. Vercel (website)
1. Sign in at https://vercel.com → **Add New → Project** → import the repository.
2. Set **Root Directory** to `website`. The framework preset is Vite. Deploy once.
   - Later Git pushes do **not** auto-deploy, because `website/vercel.json` sets `git.deploymentEnabled=false`. Only GitHub Actions deploys, and only after checks pass.
3. Copy the **Project ID** (Project → Settings → General) and your **Vercel ID** (Account Settings → General).
4. Create a token: Account Settings → Tokens. Give it an expiry and note the date.
5. Note the production domain, for example `https://habitztrackz.vercel.app`. Custom domains are optional.

## 5. GitHub secrets and variables
In the repository, go to Settings → Secrets and variables → Actions. Add everything listed in [ENVIRONMENT_VARIABLES.md](ENVIRONMENT_VARIABLES.md):
- **Secrets**:
  - `HABITZ_KEYSTORE_BASE64`
  - `HABITZ_KEYSTORE_PASSWORD`
  - `HABITZ_KEY_ALIAS`
  - `HABITZ_KEY_PASSWORD`
  - `RENDER_DEPLOY_HOOK_URL`
  - `VERCEL_TOKEN`
  - `VERCEL_ORG_ID`
  - `VERCEL_PROJECT_ID`
  - `BACKUP_DATABASE_URL`
  - `BACKUP_ENCRYPTION_PASSPHRASE`
- **Variables**:
  - `RELEASE_CERT_SHA256`: the contents of `release-cert-sha256.txt`
  - `BACKEND_URL`
  - `SITE_URL`

You can also set the secrets from a terminal. This reads each value from a file, so it never appears on screen or in shell history:
```powershell
gh secret set HABITZ_KEYSTORE_BASE64 < "$env:USERPROFILE\.habitztrackz-release\habitztrackz-release.jks.base64"
```
```powershell
gh variable set RELEASE_CERT_SHA256 --body (Get-Content "$env:USERPROFILE\.habitztrackz-release\release-cert-sha256.txt")
```
Type the passwords with `gh secret set HABITZ_KEYSTORE_PASSWORD`, which prompts for the value.

## 6. Deploy backend and website through the pipelines
1. Actions → **Backend CI/CD** → *Run workflow* on `main`. It runs the tests, then the Render deploy hook, then waits for `/health/ready`, then runs smoke checks.
2. Actions → **Website CI/CD** → *Run workflow* on `main`. It runs lint, build and validate, then a Vercel production deploy, then checks every page and the HSTS header.

## 7. First release (v1.0.0)
Deploy the backend first: `BACKEND_URL` is compiled into the APK.
```powershell
git checkout main
```
```powershell
git pull
```
```powershell
git tag v1.0.0
```
```powershell
git push origin v1.0.0
```
**Release (signed APK)** then does the following:
1. Checks the tag against `android/version.properties` and the release notes.
2. Runs the unit tests.
3. Confirms that the keystore matches `RELEASE_CERT_SHA256`.
4. Builds and verifies the signed APK.
5. Creates the GitHub Release with the APK, the `.sha256` file and `update-manifest.json`.
6. Re-downloads the published files and verifies them.
7. Commits `website/public/releases.json` and redeploys the website.

## 8. Verify production (required before calling anything "live")
- [ ] `https://<render>/health/ready` returns 200 with `"database":"ok"`.
- [ ] `https://<site>/download` shows v1.0.0. The button URL starts with `https://github.com/<you>/habitztrackz/releases/download/v1.0.0/`.
- [ ] `https://github.com/<you>/habitztrackz/releases/latest/download/update-manifest.json` downloads.
- [ ] Install the APK on a phone. Settings › About & updates should show "You're up to date" with the certificate fingerprint `CC:12:83:…:4F:8E`.
- [ ] Create a social challenge on one phone and join it from another.
- [ ] Actions → **Production monitoring** → run it manually and confirm it is green.

## Rollback
| What | How |
|---|---|
| Backend | Render → Deploys → pick the previous deploy → **Rollback**. Migrations are additive. If a migration must be reverted, run `alembic downgrade -1` from a trusted machine with `DATABASE_URL` set. |
| Website | Vercel → Deployments → the previous one → **Promote to Production**. |
| App release | Do **not** delete a release that users may have installed. Ship a fix as a higher version, for example v1.0.1; the versionCode must increase. To pull a bad build before anyone updates, edit the release on GitHub and mark the previous release as *Latest*. The manifest URL then points back to it. |
| Code | `main` keeps history. The pre-production baseline is commit `1ea5912`. |

## Troubleshooting
| Symptom | Fix |
|---|---|
| Render deploy fails with `production config` error | Check that `DATABASE_URL` is set and is not SQLite, `CORS_ORIGINS` is empty or https, and `UPDATE_MANIFEST_URL` is https. |
| `/health/ready` returns 503 | Neon is waking up (takes a few seconds), the connection string is wrong, or migrations did not run. Check the Render logs. |
| First request after idle takes ~1 min | Render Free cold start. This is expected. |
| Release fails at "Keystore certificate does not match" | `RELEASE_CERT_SHA256` and `HABITZ_KEYSTORE_BASE64` do not belong together. Never change the variable to "fix" this: installed apps trust only the original certificate. |
| Release fails at "versionCode must be greater" | Bump `VERSION_NAME` in `android/version.properties`. |
| Website deploy fails "path website/website does not exist" | The workflow runs the Vercel CLI from the repository root. Keep Root Directory = `website` in Vercel. |
| Website step "Publish release metadata" fails to push | Set workflow permissions to read/write, or let `github-actions[bot]` bypass branch protection on `main`. |
| `db-backup` fails at `pg_dump` version mismatch | The Neon project's Postgres major version is newer than 17. Change `postgresql-client-17` in `db-backup.yml` to match. |
