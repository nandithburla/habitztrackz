# HabitzTrackz — Environment Variables & Secrets

**Never** commit, paste into chat, or `echo` any value marked 🔒.

## GitHub repository → Settings → Secrets and variables → Actions

### Secrets 🔒
| Name | Used by | Value |
|---|---|---|
| `HABITZ_KEYSTORE_BASE64` | release.yml | Contents of `%USERPROFILE%\.habitztrackz-release\habitztrackz-release.jks.base64` |
| `HABITZ_KEYSTORE_PASSWORD` | release.yml | From `RELEASE_SIGNING_SECRETS.txt` in the same folder |
| `HABITZ_KEY_ALIAS` | release.yml | `habitztrackz` |
| `HABITZ_KEY_PASSWORD` | release.yml | From `RELEASE_SIGNING_SECRETS.txt` |
| `RENDER_DEPLOY_HOOK_URL` | backend.yml | **Optional.** Only if Render auto-deploy is switched off: Render → service → Settings → Deploy Hook |
| `VERCEL_TOKEN` | website.yml | **Optional.** Only for CLI deploys instead of Vercel's GitHub integration: Vercel → Account Settings → Tokens |
| `VERCEL_ORG_ID` | website.yml | **Optional**, with `VERCEL_TOKEN`: Vercel → Account Settings → General → *Vercel ID* |
| `VERCEL_PROJECT_ID` | website.yml | **Optional**, with `VERCEL_TOKEN`: Vercel → Project → Settings → General → *Project ID* |
| `BACKUP_DATABASE_URL` | db-backup.yml | Neon connection string (direct, not pooled), ideally for a read-only role |
| `BACKUP_ENCRYPTION_PASSPHRASE` | db-backup.yml | A long random passphrase. `scripts/set-github-secrets.ps1` generates it into `BACKUP_ENCRYPTION_PASSPHRASE.txt` in the key folder; back it up with the signing key. Without it, backups cannot be restored |

### Variables (not secret)
| Name | Example | Used by |
|---|---|---|
| `RELEASE_CERT_SHA256` | `cc1283dd…354f8e` (64 lowercase hex) | release.yml (pins the key and is compiled into the app) |
| `BACKEND_URL` | `https://habitztrackz-api.onrender.com` | backend.yml, release.yml (compiled into the app), monitoring.yml |
| `SITE_URL` | `https://habitztrackz.vercel.app` | website.yml, monitoring.yml |

Define secrets and variables at **repository** level. The jobs that deploy run in a GitHub Environment named `production`, which is created automatically the first time it is used. You can add required reviewers to that environment for an approval gate.

## Render (backend service → Environment)
| Name | Value |
|---|---|
| `ENVIRONMENT` | `production` (set by `render.yaml`) |
| `DATABASE_URL` 🔒 | Neon **direct** connection string, e.g. `postgresql://USER:PASSWORD@ep-xxx.REGION.aws.neon.tech/habitztrackz?sslmode=require`. The app rewrites the scheme to `postgresql+psycopg` |
| `UPDATE_MANIFEST_URL` | `https://github.com/nandithburla/habitztrackz/releases/latest/download/update-manifest.json` (set by `render.yaml`) |
| `CORS_ORIGINS` | empty, because the Android app does not need CORS |
| `TRUSTED_PROXY_HOPS` | `1` (Render's proxy) |
| `PYTHON_VERSION` | `3.12.8` |
| `OPENROUTER_API_KEY_1` 🔒 … `OPENROUTER_API_KEY_4` 🔒 | OpenRouter keys for the AI assistant, tried in order 1 → 4. Set at least one; without any, the assistant reports "not set up". A key that is invalid or out of credit is skipped for an hour, a rate-limited one for its Retry-After (60 s default) |

Optional tuning, with defaults:
- `OPENROUTER_MODELS=google/gemma-4-31b-it:free,meta/muse-ember-1.1:free,openrouter/free` (up to 3, tried in order by OpenRouter; keep `:free` models to avoid charges)
- `OPENROUTER_VISION_MODELS=google/gemma-4-31b-it:free,nvidia/nemotron-3.5-super-vl:free,openrouter/free` (used for meal photos; same rules)
- `RATE_LIMIT_ASSISTANT=12` (per client per minute), `ASSISTANT_DAILY_LIMIT_PER_IP=150`, `ASSISTANT_DAILY_LIMIT_TOTAL=1500`
- `ASSISTANT_ATTEMPT_TIMEOUT_SECONDS=20`, `ASSISTANT_TOTAL_TIMEOUT_SECONDS=50`
- `RESULT_RETENTION_DAYS=7`
- `MAX_CHALLENGE_DAYS=365`
- `MAX_PARTICIPANTS=50`
- `MAX_PENDING_REQUESTS=100`
- `RATE_LIMIT_DEFAULT=120`
- `RATE_LIMIT_CREATE=5`
- `RATE_LIMIT_INVITE_LOOKUP=20`
- `RATE_LIMIT_JOIN=10`
- `RATE_LIMIT_WINDOW_SECONDS=60`

The production guard refuses to start the service if:
- `DATABASE_URL` is SQLite;
- `CORS_ORIGINS` contains `*` or an http origin;
- `UPDATE_MANIFEST_URL` is not https.
- `OPENROUTER_BASE_URL` is not https.

## Vercel (project → Settings → Environment Variables)
| Name | Value |
|---|---|
| `VITE_SUPPORT_EMAIL` | Optional. A support address you control. If unset, the Contact page shows only GitHub Issues |

## Android build properties (Gradle `-P`, set by release.yml)
| Property | Source |
|---|---|
| `habitz.githubRepo` | `${{ github.repository }}`. Builds the manifest URL and the allowed APK URL prefix |
| `habitz.releaseCertSha256` | `vars.RELEASE_CERT_SHA256` |
| `habitz.socialApiBaseUrl` | `vars.BACKEND_URL`, https only. If empty, social challenges are disabled in that build |

Signing comes from environment variables only:
- `HABITZ_KEYSTORE_FILE`
- `HABITZ_KEYSTORE_PASSWORD` 🔒
- `HABITZ_KEY_ALIAS`
- `HABITZ_KEY_PASSWORD` 🔒

## Local development
- `backend/.env.example`: copy it to `backend/.env`. That file is gitignored.
- `android/local.properties` (gitignored) holds `sdk.dir`.
