<div align="center">

# HabitzTrackz

**Three apps in one, offline-first, for Android.**
A habit tracker, a nutrition tracker and a workout tracker, with no account and no cloud.

[![Latest release](https://img.shields.io/github/v/release/nandithburla/habitztrackz?label=download&color=16a34a)](https://habitztrackz.vercel.app/apk)
[![Android CI](https://img.shields.io/github/actions/workflow/status/nandithburla/habitztrackz/android-ci.yml?branch=main&label=android%20ci)](https://github.com/nandithburla/habitztrackz/actions/workflows/android-ci.yml)
![Android 9+](https://img.shields.io/badge/android-9%2B-3ddc84)
![Kotlin](https://img.shields.io/badge/kotlin-jetpack%20compose-7f52ff)

[**Download the APK**](https://habitztrackz.vercel.app/apk) · [Website](https://habitztrackz.vercel.app) · [Releases](https://github.com/nandithburla/habitztrackz/releases)

</div>

---

## Why HabitzTrackz

- **Private by design.** Your habits, records and notes are stored on your phone. Only optional features you turn on (the assistants and social challenges) send anything. You don't need an account, and there is no tracking or advertising.
- **Simple on the surface.** One tap marks a habit done. Everything else is a tap or a long-press away.
- **Works offline.** Every core feature works with no internet connection.

## Three apps in one

Tap the app name at the top of the screen to switch. Each app has its own tabs, and its notifications carry its name.

| App | What it does |
|---|---|
| ✅ **Habit tracker** | Habits, streaks, reminders, full-screen alarms, calendar, insights and the assistant (details below). |
| 🍽️ **Nutrition** | Daily calorie and protein targets, calculated or your own, food by meal, weigh-ins and weekly advice. Its optional assistant reads a photo of your plate, a menu or text and works out the calories for you to check and save. |
| 🏋️ **Workout tracker** | A split you can edit, set-by-set logging with last time's numbers, personal bests, weekly sets per muscle, a rest timer and reminders. Its optional assistant turns pasted gym notes into clean sets. |

## Habit tracker features

| | |
|---|---|
| **Today** | This week at a glance with a coloured dot for each day, a progress ring, and one clean row per habit with a check circle. Long-press a habit for Edit, History, Pause, Delete or Select (to pause or delete several at once). |
| **Five habit types** | Yes / No, Numerical (glasses, pages), Duration (with a timer), Limit (stay under) and Quit / Avoid. |
| **Habit report** | Days since starting, days completed, current and best streak, a month calendar, and completion by weekday. |
| **Real alarms** | A full-screen alarm, even on the lock screen. Each alarm has its own name, sound (built-in, ringtone or your own file), volume, gentle wake-up, snooze and wallpaper. |
| **Reminders** | Notifications with snooze, "remind again if not done", and quiet hours. |
| **Calendar & analytics** | Heatmaps, trends, and month-over-month progress. |
| **Achievements & challenges** | Milestones to unlock and personal challenges. Social challenges are optional. |
| **Home-screen widgets** | Check off habits without opening the app. |
| **Assistant** *(optional)* | Create and update habits by chatting or speaking. It is off until you agree, and it sends only your messages and habit names. |
| **Backup & lock** | Encrypted (AES-256) backups you control, automatic daily backups, and a biometric app lock. Hiding habit names on the lock screen and blocking screenshots are optional. |
| **Updates** | The app checks for new versions and lets you choose when to install them. |

## Install

1. On your Android phone (Android 9 or newer), open **[habitztrackz.vercel.app/apk](https://habitztrackz.vercel.app/apk)**.
2. Open the downloaded file and allow installs from your browser if Android asks.
3. Later updates appear inside the app under **Settings → About & updates**.

Every APK is signed with the same release key and published by the release workflow from a tagged commit.

## How it's built

```
┌─────────────────────────┐        optional         ┌──────────────────────┐      ┌──────────────┐
│  Android app            │ ──────────────────────▶ │  API (FastAPI)       │ ───▶ │  Neon        │
│  Kotlin · Compose       │   assistant, social     │  hosted on Render    │      │  Postgres    │
│  Room · Hilt · Glance   │   challenges, updates   └──────────────────────┘      └──────────────┘
│  all habit data on-device                          ┌──────────────────────┐
└─────────────────────────┘ ◀────── APK + notes ──── │  Website (React)     │ ◀── GitHub Releases
                                                     │  hosted on Vercel    │
                                                     └──────────────────────┘
```

| Part | Folder | Stack | Hosting |
|---|---|---|---|
| Android app | [`android/`](android/) | Kotlin, Jetpack Compose, Material 3, Room, Hilt, DataStore, Glance, WorkManager | Signed APK on GitHub Releases |
| API | [`backend/`](backend/) | FastAPI, SQLAlchemy, Alembic | Render, with Neon Postgres |
| Website | [`website/`](website/) | React, Vite | Vercel |
| CI/CD | [`.github/workflows/`](.github/workflows/) | GitHub Actions | Build, tests on API 28 and 34 emulators, signed releases |

## Development

**Android** (from `android/`):

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

**API** (from `backend/`):

```powershell
python -m venv .venv
```
```powershell
.\.venv\Scripts\pip install -r requirements-dev.txt
```
```powershell
.\.venv\Scripts\python -m pytest -q
```

**Website** (from `website/`):

```powershell
npm ci
```
```powershell
npm run build
```

Secrets are never committed. Each one is listed in [docs/ENVIRONMENT_VARIABLES.md](docs/ENVIRONMENT_VARIABLES.md).

## Releasing

1. Set the new version in `android/version.properties`.
2. Add `android/release-notes/X.Y.Z.json`.
3. Push to `main` and wait for Android CI to pass.
4. Tag the release. The workflow signs the APK, publishes the release, and updates the website and the in-app update feed.

```powershell
git tag vX.Y.Z
```
```powershell
git push origin vX.Y.Z
```

Details are in [docs/ANDROID_RELEASE.md](docs/ANDROID_RELEASE.md).

## Documentation

| Topic | Doc |
|---|---|
| Architecture and hosting | [PRODUCTION_ARCHITECTURE.md](docs/PRODUCTION_ARCHITECTURE.md) |
| Going live step by step | [PRODUCTION_DEPLOYMENT.md](docs/PRODUCTION_DEPLOYMENT.md) |
| Design system | [DESIGN_AND_ARCHITECTURE.md](docs/DESIGN_AND_ARCHITECTURE.md) |
| Releases and signing | [ANDROID_RELEASE.md](docs/ANDROID_RELEASE.md) |
| In-app updates | [APP_UPDATE_SYSTEM.md](docs/APP_UPDATE_SYSTEM.md) |
| Workflows | [GITHUB_ACTIONS.md](docs/GITHUB_ACTIONS.md) |
| Environment variables | [ENVIRONMENT_VARIABLES.md](docs/ENVIRONMENT_VARIABLES.md) |
| Security | [SECURITY_AUDIT.md](docs/SECURITY_AUDIT.md) |
| Testing | [TESTING_REPORT.md](docs/TESTING_REPORT.md) |
| Maintenance | [MAINTENANCE_GUIDE.md](docs/MAINTENANCE_GUIDE.md) |
| Project audit | [PROJECT_AUDIT.md](docs/PROJECT_AUDIT.md) |

---

<div align="center">
Made by <a href="https://github.com/nandithburla">Nandith Burla</a>
</div>
