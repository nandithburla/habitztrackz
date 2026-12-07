# HabitzTrackz V1.0 — Offline-First, Privacy-Focused Android Habit Tracker

Complete production repository for **HabitzTrackz V1.0**, consisting of:

1. **[Design System & Technical Architecture](docs/DESIGN_AND_ARCHITECTURE.md)** — Original visual identity (*Kinetic Jade* & *Streak Ember*), Light/Dark Material 3 tokens, 5-tab navigation architecture, full screen inventory & specifications, Room schema, Android platform risk mitigations, and V1.1 forward-compatibility hooks.
2. **[Native Android App](android/)** — Kotlin + Jetpack Compose + Material 3 + Room + DataStore + Hilt + WorkManager + AlarmManager + AndroidX Biometric + Jetpack Glance Widgets + Retrofit + Kotlin Serialization (`minSdk 28`, `targetSdk 35`).
3. **[Social Challenges & Updates Backend](backend/)** — Minimal FastAPI + PostgreSQL API powering optional honour-based social challenges (anonymous ID, display name, progress % only) and signed APK release checks.
4. **[Promotional Website](website/)** — Standalone React + Vite promotional site configured for Vercel (`vercel.json`), featuring Home, About, Features, Screenshots, APK Download, Release Notes, Contact, Privacy Policy, and Terms of Use (zero web tracker, zero accounts).

## Quick Verification Commands

### Android (Unit Tests + APK Build)
```powershell
cd android
gradle :app:testDebugUnitTest :app:assembleDebug
```
Output APK: `android/app/build/outputs/apk/debug/app-debug.apk`

### Backend (FastAPI + PostgreSQL)
```powershell
cd backend
pytest -v
# Or run with PostgreSQL 16 via Docker:
docker compose up --build
```

### Website (Vercel)
```powershell
cd website
npm install
npm run build
```
