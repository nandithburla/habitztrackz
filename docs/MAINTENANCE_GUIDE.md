# HabitzTrackz — Maintenance Guide

## Routine
| When | Task |
|---|---|
| Automatically, every 6 h | **Production monitoring** workflow. A failed run makes GitHub email you. |
| Automatically, daily | **Database backup** workflow (encrypted artifact, kept 30 days). |
| Weekly | Glance at the Actions tab for red runs. Check Render → Metrics and Neon → Usage, which should stay far below free limits. |
| Monthly | Merge dependency updates: the backend's pinned `requirements*.txt`, website `npm outdated`, Android libraries and AGP. Every change goes through a PR so CI runs first. |
| Before the Vercel token expires | Create a new token and update the `VERCEL_TOKEN` secret. |
| Every 3 months | Do a **restore drill** (below) to prove backups actually work. |
| Yearly | Review [SECURITY_AUDIT.md](SECURITY_AUDIT.md). Confirm that the free-tier terms still allow $0 operation. Raise `targetSdk` to Google's current requirement. |

## Restoring the database
**Option 1: Neon restore window** (covers roughly the last 6 h on Free)
1. Neon → project → Branches → **Restore**, and choose the time.
2. Alternatively, create a branch at a past time, inspect it, and then promote it.

**Option 2: encrypted daily dump**
1. Actions → **Database backup** → pick a run → download the artifact. You get `habitztrackz-YYYYMMDD.dump.gpg`.
2. Decrypt it. GnuPG asks for `BACKUP_ENCRYPTION_PASSPHRASE`, which comes from your password manager:
   ```powershell
   gpg --output habitz.dump --decrypt habitztrackz-YYYYMMDD.dump.gpg
   ```
3. Restore into a **new Neon branch first**, never straight into production. Pass the branch connection string through an environment variable, not on the command line:
   ```powershell
   pg_restore --no-owner --no-privileges --clean --if-exists -d $env:RESTORE_URL habitz.dump
   ```
4. Point Render's `DATABASE_URL` at the restored branch only after you have checked it. Then delete the local `habitz.dump`.

## Rotating credentials
| Credential | How |
|---|---|
| Neon password | Neon → Roles → Reset password. Update Render `DATABASE_URL`, which redeploys automatically, and the `BACKUP_DATABASE_URL` secret. |
| Render deploy hook | Render → Settings → regenerate the deploy hook, then update `RENDER_DEPLOY_HOOK_URL`. |
| Vercel token | Create a new one, update `VERCEL_TOKEN`, then revoke the old one. |
| Backup passphrase | Update `BACKUP_ENCRYPTION_PASSPHRASE`. **Keep the old passphrase** for as long as older artifacts exist (30 days). |
| Release signing key | **Do not rotate.** Android identifies the app by this key. Rotating requires APK Signature Scheme v3 key rotation (`apksigner rotate`) and a carefully tested release. Plan it as its own project. |

## Changing the backend
1. Edit the models, then generate a migration:
   ```powershell
   alembic revision --autogenerate -m "describe change"
   ```
   Run it from `backend/` with `DATABASE_URL` pointing at a local database.
2. Review the generated file by hand. Migrations must be backward-compatible with the API version that is currently live: add first, remove in a later release.
3. CI runs upgrade, check, downgrade and upgrade on PostgreSQL 16, plus the test suite.
4. Merge to `main`. The deploy happens automatically after tests pass, and Render runs `alembic upgrade head` on start.

## Changing the Android app
- Bump the Room version, add a `Migration`, commit the exported schema in `android/app/schemas/`, and extend `HabitzMigrationTest`.
- **Never** use `fallbackToDestructiveMigration`.
- To release, follow [ANDROID_RELEASE.md](ANDROID_RELEASE.md).

## Changing the website
Edit `website/src`, then run:
```powershell
npm run lint
```
```powershell
npm run build
```
```powershell
npm run validate
```
Open a PR. Merging deploys the site. **Never hard-code** an APK link: the Download page reads `releases.json`, which the release pipeline maintains.

## Handling incidents
| Incident | First steps |
|---|---|
| API down | Check Render → Events/Logs. Look for Neon quota or suspension under Neon → Usage. Roll back to the previous Render deploy if a deploy caused it. Social challenges are optional, so the rest of the app keeps working offline. |
| Bad release shipped | Mark the previous release as *Latest* on GitHub (see ANDROID_RELEASE.md), then ship a fix as a higher version. |
| Suspected key or secret leak | Rotate the affected credential immediately (table above). If it is the signing key, remove the GitHub secrets and contact users via the website. Existing installs still verify the old certificate. |
| Abuse or spam challenges | Lower the `RATE_LIMIT_*` values in Render. Delete rows by challenge ID in Neon's SQL editor if needed. Results are purged 7 days after a challenge ends anyway. |

## Costs
Current monthly cost: **$0**.
- Render Free
- Neon Free
- Vercel Hobby
- GitHub Free with a public repository

Nothing should be upgraded without the owner's explicit approval. Ways the cost could change:
- Wanting an always-on API (Render Starter).
- Commercial use of the website. Vercel Hobby is non-commercial, so move to Pro or to Cloudflare Pages.
- Data growth beyond Neon Free.
