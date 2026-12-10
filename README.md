# HabitzTrackz: an offline-first, privacy-focused Android habit tracker

| Part | Folder | Production host |
|---|---|---|
| Native Android app (Kotlin, Compose, Room, Hilt, Glance, Biometric; minSdk 28, targetSdk 35) | [`android/`](android/) | Signed APK on **GitHub Releases** |
| Social-challenge API (FastAPI, SQLAlchemy, Alembic) | [`backend/`](backend/) | **Render** Free, using a **Neon** Postgres database |
| Website (React and Vite, static) | [`website/`](website/) | **Vercel** Hobby |
| CI/CD | [`.github/workflows/`](.github/workflows/) | GitHub Actions |

Personal habit data never leaves the phone. There are no accounts, no telemetry and no AWS.

## Documentation
| Topic | Doc |
|---|---|
| Audit findings and fixes | [docs/PROJECT_AUDIT.md](docs/PROJECT_AUDIT.md) |
| Architecture and hosting decisions | [docs/PRODUCTION_ARCHITECTURE.md](docs/PRODUCTION_ARCHITECTURE.md) |
| **Step-by-step go-live** | [docs/PRODUCTION_DEPLOYMENT.md](docs/PRODUCTION_DEPLOYMENT.md) |
| Workflows | [docs/GITHUB_ACTIONS.md](docs/GITHUB_ACTIONS.md) |
| Secrets and variables | [docs/ENVIRONMENT_VARIABLES.md](docs/ENVIRONMENT_VARIABLES.md) |
| Signing and releasing the APK | [docs/ANDROID_RELEASE.md](docs/ANDROID_RELEASE.md) |
| In-app updates | [docs/APP_UPDATE_SYSTEM.md](docs/APP_UPDATE_SYSTEM.md) |
| Security | [docs/SECURITY_AUDIT.md](docs/SECURITY_AUDIT.md) |
| Test results and the manual test plan | [docs/TESTING_REPORT.md](docs/TESTING_REPORT.md) |
| Operations | [docs/MAINTENANCE_GUIDE.md](docs/MAINTENANCE_GUIDE.md) |
| Design system | [docs/DESIGN_AND_ARCHITECTURE.md](docs/DESIGN_AND_ARCHITECTURE.md) |

## Local development
Android: unit tests and a debug APK. Run these from `android/`.
```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

Backend: run these from `backend/`. The first time, create a virtual environment and install the dev requirements:
```powershell
python -m venv .venv
```
```powershell
.\.venv\Scripts\pip install -r requirements-dev.txt
```
Then lint and test:
```powershell
.\.venv\Scripts\python -m ruff check .
```
```powershell
.\.venv\Scripts\python -m pytest -q
```

Website: run these from `website/`.
```powershell
npm ci
```
```powershell
npm run lint
```
```powershell
npm run build
```
```powershell
npm run validate
```

## Releasing
1. Bump `android/version.properties`.
2. Add `android/release-notes/X.Y.Z.json`.
3. Merge to `main`.
4. Push the tag:
   ```powershell
   git tag vX.Y.Z
   ```
   ```powershell
   git push origin vX.Y.Z
   ```

The full procedure is in [docs/ANDROID_RELEASE.md](docs/ANDROID_RELEASE.md).
