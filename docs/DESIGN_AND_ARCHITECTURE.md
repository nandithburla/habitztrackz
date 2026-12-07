# HabitzTrackz V1.0 — Design System, UI/UX Specification & Technical Architecture

> **Product:** HabitzTrackz (Native Android, Offline-First, Privacy-Focused Habit Tracker)  
> **Target Release:** V1.0 (with V1.1 forward-compatibility)  
> **Minimum SDK:** Android 9.0 (API 28) | **Target SDK:** Android 15 (API 35)  
> **Stack:** Kotlin · Jetpack Compose · Material 3 · Room · DataStore · Hilt · WorkManager · AlarmManager · Biometric · Glance · Retrofit · Kotlin Serialization · FastAPI + PostgreSQL · Vercel

---

## 1. Product Understanding, Risks & Platform Constraints

### 1.1 Executive Summary
HabitzTrackz is an offline-first, privacy-respecting native Android habit tracking application distributed via direct APK from its promotional website. All personal habit data, schedules, progress logs, journal entries, compressed photos, and analytics remain strictly on-device in a local Room SQLite database with one local profile per device and zero mandatory accounts or cloud sync. Optional internet connectivity powers only two isolated features:
1. **Honour-based Social Challenges** (anonymous participant ID, chosen display name, linked habit progress percentage only—never habit names, notes, journals, or private history).
2. **APK Update Checks** (fetching release metadata, verifying APK SHA-256 & signing certificate digest before invoking Android's system PackageInstaller with explicit user approval).

### 1.2 Technical Risks, Android Platform Restrictions & Mitigations

| Risk / Platform Constraint | Impact | Architectural Mitigation |
|---|---|---|
| **Exact Alarms on Android 12+ (API 31–35)** | `SCHEDULE_EXACT_ALARM` may be revoked by the user; `USE_EXACT_ALARM` is restricted on Play Store (APK distribution allows `SCHEDULE_EXACT_ALARM` with graceful fallback). | Check `AlarmManager.canScheduleExactAlarms()`. When granted, schedule with `setAlarmClock` / `setExactAndAllowWhileIdle`. When denied, fall back to inexact alarms + WorkManager and show a clear non-blocking banner linking to system exact-alarm settings. Never promise guaranteed delivery in Doze/OEM battery killers. |
| **Notification Permission on Android 13+ (API 33+)** | `POST_NOTIFICATIONS` must be requested at runtime. | Request only when user enables their first reminder or toggles notifications in Settings/Onboarding (never upfront on cold start). |
| **Background Execution & Reboot Persistence** | Pending `AlarmManager` alarms are cleared on device reboot or app update. | Register `BootCompletedReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIMEZONE_CHANGED`, `TIME_SET`) to reschedule all active reminders immediately. |
| **Time Zone & Habit-Day Boundary Changes** | Travelling across time zones or customizing day start (e.g., 04:00 AM) can corrupt naive epoch-based streaks. | Store habit occurrence dates as ISO `LocalDate` strings (`YYYY-MM-DD`) in local time. `HabitDayClock` computes the logical habit date using the user's configured `dayStartHour` / `dayStartMinute`. Reminders store local wall-clock `hour`/`minute` and recompute trigger instants on `TIMEZONE_CHANGED`. |
| **Historical Schedule / Target Mutations** | Editing a habit's schedule or target must not rewrite past records or corrupt historical completion rates. | Append-only `habit_schedule_versions` table (`effectiveFromDate`). Every `HabitRecordEntity` also snapshots `targetValueSnapshot` and `habitTypeSnapshot` at log time. `ScheduleEngine` and `StreakEngine` resolve the active schedule version for each historical date. |
| **Biometric Lock & Widget Privacy** | Widgets run in launcher process and stay visible when the app is locked. | When `biometricLockEnabled == true` and session is locked, Glance widgets render a clean generic "HabitzTrackz Locked — Tap to unlock" state without exposing habit names or counts. Lock-screen notifications default to `VISIBILITY_PRIVATE` with generic public text ("Habit reminder due"). |
| **Scoped Storage & External Backups** | Android 10+ restricts direct filesystem access; app-private backups are wiped on uninstall. | Use Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) for user-selected external backup folder; store automatic daily rolling backups (max 7) in app-private storage with clear UI disclosure that uninstalling deletes app-private files. |
| **APK Self-Update Security** | MITM or tampered APK could compromise user data. | Download over HTTPS, verify SHA-256 checksum, verify downloaded APK's signing certificate SHA-256 matches the currently installed app's `PackageInfo.signingInfo` signature before launching `ACTION_INSTALL_PACKAGE` via `FileProvider`. |
| **Social Backend Outages** | Offline or server errors must never block or crash personal tracking. | Separate `SocialChallengeRepository` with local Room cache (`social_challenges_cache`), strict timeouts, clear offline banners, and independent error handling. |

---

## 2. Original Brand Identity & Visual Direction

### 2.1 Brand Concept: **"Momentum, Crafted Calmly"**
HabitzTrackz avoids neon gamification clutter and sterile enterprise tables. Its identity draws from precision chronographs and botanical notebooks: calm warm-slate neutrals paired with an energizing **Deep Emerald-Teal ("Kinetic Jade")** primary accent and a warm **Amber-Terracotta ("Streak Ember")** secondary accent reserved for streaks and milestones.

### 2.2 Logo & App Icon Direction
- **App Icon (Adaptive Vector):** A rounded squircle deep forest-slate canvas (`#0E1F1C`) featuring three rising geometric cadence bars forming an abstract stylized **"H"** whose final bar resolves into a crisp upward checkmark arc in Kinetic Jade (`#10B981` → `#34D399` subtle monochrome tonal step) with a small Streak Ember dot (`#F59E0B`) crowning the rhythm.
- **Wordmark:** `HabitzTrackz` set in geometric sans-serif SemiBold with tight `-0.02em` tracking; `Habitz` in primary text color and `Trackz` accented in Kinetic Jade.

### 2.3 Color Palette (Light & Dark Themes — Independently Tuned)
Dark mode is **not** a color inversion; it uses elevated obsidian-slate surfaces (`#0D1114` → `#141A1F` → `#1C242B`) with desaturated luminous accents that pass WCAG AA (≥4.5:1 body, ≥3:1 UI elements) without halation.

| Semantic Token | Light Mode Hex | Dark Mode Hex | Usage |
|---|---|---|---|
| `primary` | `#0F766E` (Deep Jade) | `#2DD4BF` (Luminous Jade) | Primary actions, active tabs, completion rings |
| `onPrimary` | `#FFFFFF` | `#042F2E` | Icons/labels on primary |
| `primaryContainer` | `#CCFBF1` | `#115E59` | Tonal buttons, active chips |
| `secondary` | `#D97706` (Streak Ember) | `#FBBF24` (Warm Amber) | Streaks, achievements, personal records |
| `secondaryContainer` | `#FEF3C7` | `#451A03` | Streak pills, highlight badges |
| `tertiary` | `#4F46E5` (Focus Indigo) | `#818CF8` | Challenges, duration timers, analytics accents |
| `background` | `#F7F9F8` | `#0D1114` | Root canvas |
| `surface` | `#FFFFFF` | `#141A1F` | Primary cards, bottom bar |
| `surfaceVariant` | `#EDF2F0` | `#1E272E` | Secondary containers, input fills, calendar cells |
| `outline` | `#D5DFDB` | `#2D3A43` | Subtle 1dp dividers, card borders |
| `onSurface` | `#111A18` | `#ECF2F0` | Primary text |
| `onSurfaceVariant` | `#4D5E59` | `#94A8A2` | Secondary labels, captions |
| `statusCompleted` | `#059669` | `#34D399` | Completed habit state |
| `statusPartial` | `#0284C7` | `#38BDF8` | Partial progress state |
| `statusPending` | `#64748B` | `#94A3B8` | Pending state |
| `statusSkipped` | `#D97706` | `#FBBF24` | Skipped occurrence |
| `statusMissed` | `#DC2626` | `#F87171` | Missed occurrence |
| `statusPaused` | `#7C3AED` | `#A78BFA` | Paused habit state |

### 2.4 Typography Hierarchy
Uses clean geometric sans-serif (`Plus Jakarta Sans` / system fallback `SansSerif` with tabular numerals `tnum` on all counters, timers, and charts):
- `displayLarge`: 32sp Bold, `-0.5sp` tracking (Dashboard completion %, hero stats)
- `headlineMedium`: 24sp SemiBold (Screen titles)
- `titleLarge`: 20sp SemiBold (Section headers, modal titles)
- `titleMedium`: 16sp SemiBold (Habit card titles)
- `bodyLarge`: 15sp Regular, 22sp line height (Journal body, descriptions)
- `bodyMedium`: 13sp Regular (Subtitles, schedule summaries)
- `labelLarge`: 14sp SemiBold (Buttons, tabs)
- `labelSmall`: 11sp Medium (Badges, heatmap weekdays, status pills)

### 2.5 Spacing, Radii & Elevation Tokens
- **Spacing Scale:** `xs = 4dp`, `sm = 8dp`, `md = 12dp`, `lg = 16dp`, `xl = 24dp`, `xxl = 32dp`
- **Corner Radii:** `card = 18dp`, `chip = 12dp`, `button = 14dp`, `sheet = 24dp`, `heatmapCell = 4dp`
- **Touch Targets:** Minimum `48dp × 48dp` for all interactive controls.
- **Iconography:** Rounded Material Symbols / Material Icons Rounded (`24dp` navigation, `20dp` actions, `18dp` metadata) + curated 32-icon habit library across Health, Focus, Mind, Fitness, Finance, Learning, Quit, Lifestyle.

---

## 3. Navigation Architecture

### 3.1 Top-Level Navigation (5-Destination Material 3 Navigation Bar)
| Tab | Route | Purpose |
|---|---|---|
| **Today** | `dashboard` | Daily execution hub (Minimal / Detailed / Template modes), quick actions, FAB to create habit |
| **Calendar** | `calendar` | Weekly, Monthly, and Yearly Heatmap views + Daily Summary + Journal jump |
| **Insights** | `analytics` | Overall & per-habit analytics, charts, CSV export, Achievements entry |
| **Journal** | `journal` | Daily reflections, mood tracker, tags, compressed photos, habit-specific notes |
| **Compete** | `challenges` | Personal Challenges & online Social Challenges (clearly separated tabs) |

**Why this structure works:** Every core daily loop (do habit → review calendar → inspect insights → journal → check challenges) is 1 tap away with zero hamburger-menu burying. Secondary utilities (**Achievements**, **Settings**, **Backup**, **Privacy/Biometric**, **Notifications**, **Updates**) are cleanly reachable via the top app bar profile/settings icon and contextual cards without bloating the bottom bar beyond 5 destinations.

### 3.2 Deep Links
- `habitztrackz://habit/{habitId}` — Opens Habit Detail (used by notifications & widgets)
- `habitztrackz://habit/{habitId}/timer` — Opens Habit Detail with Duration Timer sheet active
- `habitztrackz://challenge/join/{inviteCode}` — Opens Social Challenges prefilled with invite code
- `habitztrackz://journal/{dateIso}` — Opens Journal for specific date

---

## 4. Complete Screen Inventory & Specifications

| # | Screen / Modal | Purpose & Key Components | Empty / Loading / Error States |
|---|---|---|---|
| 1 | **OnboardingFlow** | 4 concise slides: Welcome/Offline-first philosophy, 5 Habit Types & Schedules, Privacy/Biometric overview, Local Profile setup (optional name + avatar + day boundary + theme). | Skippable optional fields; inline validation; zero account prompts. |
| 2 | **BiometricLockScreen** | Full-screen privacy shield shown on app open when Biometric Lock is enabled. Auto-invokes `BiometricPrompt` with `BIOMETRIC_STRONG \| DEVICE_CREDENTIAL` fallback. | Clear "Unlock with Biometrics or Device PIN" CTA; retry state on cancellation. |
| 3 | **DashboardScreen** | 3 presentation modes: **Minimal** (clean checklist + progress ring), **Detailed** (hero ring, streak summary, reminders strip, pending/completed groups, category filter), **Customizable Template** (selectable presets: *Focus Grid*, *Morning-Evening Split*, *Compact Tracker* + section visibility toggles). Top bar: Profile/Settings, Achievements trophy, Dashboard Mode switcher. FAB: `+ New Habit`. | Empty: Illustrated "Start your first habit" CTA + quick starter suggestions. Loading: Skeleton shimmer cards. |
| 4 | **CreateEditHabitScreen** | Clean 2-tier form. **Essentials:** Name, Description, Type (Yes/No, Numerical, Duration, Quit/Avoid, Limit), Target & Unit, Category, Group/Folder, Icon picker, Color picker, Optional custom image, Visual Schedule builder (Daily, Weekdays, Weekly frequency, Interval, Specific dates), Priority, Start Date. **Expandable Advanced Settings:** Streak rules, Skip behaviour, Multiple reminders (time, sound, vibration, snooze 5/10/15/30m, repeat count/interval, alarm-style toggle, important quiet-hours override), Pause/Resume, Auto-complete & above-target retention. | Inline field validation; warns clearly that schedule/target edits apply from selected effective date without altering past history. |
| 5 | **HabitDetailScreen** | Single habit command center: Header with icon/color/custom photo, Today's progress widget (Quick +/- / Manual entry / Duration Timer / Complete / Skip / Pause), Streak cards (Current, Longest, Status explanation badge), 12-week mini heatmap, Schedule & Reminders summary, Habit-specific notes, Quick links to Full History, Individual Analytics, and Edit. | Shows "Not scheduled today" badge cleanly on unscheduled days while still allowing optional bonus logging. |
| 6 | **HabitHistoryScreen** | Chronological filterable log of all occurrences (Completed, Partial, Skipped, Missed, Paused) with date, logged value vs historical target snapshot, notes, and safe retroactive edit dialog. | Empty: "No history recorded yet." |
| 7 | **CalendarHeatmapScreen** | Segmented switcher: **Week** / **Month** / **Year Heatmap**. Color-coded intensity cells showing daily completion %. Tapping any date reveals an interactive **Daily Summary Panel** (completion %, list of scheduled habits with status, quick jump to Habit Detail or that date's Journal entry). | Displays clean neutral cells for dates prior to earliest habit start date. |
| 8 | **AnalyticsScreen** | Two tabs: **Overview** (Overall completion rate, active/longest streaks, total completions, 30-day trend chart, weekday performance bar chart, habit leaderboard) & **By Habit** (selector + per-habit completion %, streak history, missed vs skipped breakdown, schedule adherence). Top action: **Export CSV** (via SAF) + **Achievements** shortcut. V1.1 placeholder note for PDF reports is clearly marked as upcoming or omitted from active buttons. | Empty: Helpful guide explaining stats appear after logging habits. |
| 9 | **JournalScreen** | Date-indexed journal feed + search/tag/mood filters. **JournalEditorSheet:** Rich daily text, 5-level Mood selector, custom Tags, compressed Photo attachment gallery (stored in app-private compressed WebP/JPEG), linked Habit-Specific Notes. Shows journal photo storage usage. | Empty: "Capture today's reflection" CTA. |
| 10 | **AchievementsScreen** | Filterable showcase across all 6 V1.0 built-in categories: Consistency, Completion Milestones, Streak Milestones, Personal Records, Challenge Milestones, Special. Shows unlocked date, progress bar toward next tier, and lock state. | Shows locked milestones transparently with progress indicators. |
| 11 | **ChallengesScreen** | Two clean tabs: **Personal** (Predefined templates + Create Custom Challenge + Active/Completed cards with progress bars & auto-completion) and **Social** (Explicit online status indicator, Anonymous ID & Display Name bar, Create Challenge / Join via Code or Link, Pending Join Requests with Creator Approve/Reject, Participant Removal, Leaderboard, Link Local Habit picker showing exact privacy preview: *"Only progress % is shared"*, Early Terminate, Past Results archive). | Social offline state: Friendly offline card with cached read-only view and Retry button; never impacts Personal tab. |
| 12 | **SettingsScreen** | Grouped Material 3 list: Appearance (Light/Dark/System), Dashboard Layout, Regional & Time (Date format, 12/24h, First day of week, Units, Habit-day boundary), Notifications & Quiet Hours, Privacy & Security, Backup & Restore, Storage Usage, Check for Updates, Reset Preferences, Help & Support, Open-Source Licences, Privacy Policy, Terms of Use. | Confirmation dialogs for destructive actions (Reset Preferences). |
| 13 | **PrivacySecurityScreen** | Biometric Lock toggle (with device capability check), Lock-screen notification privacy toggle (defaults to hiding habit names), Widget locked-state explanation, Local Profile editor, Data privacy guarantee summary. | Clear notice if device has no enrolled screen lock / biometrics. |
| 14 | **NotificationSettingsScreen** | Global quiet hours window, default snooze duration (5/10/15/30 min), default vibration/sound, Android permission status dashboard (`POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, battery optimization advisory) with direct system settings links. | Clear honest messaging on Android Doze / OEM limitations. |
| 15 | **BackupRestoreScreen** | Storage breakdown (DB + Journal photos + Auto backups), Daily Auto-Backup toggle (keeps latest 7; explicit warning that app-private backups are lost on uninstall), External Backup Folder selector (SAF), Manual Backup (JSON, optional AES-256-GCM password encryption, optional photo bundle inclusion), Restore flow (file picker, password prompt if encrypted, pre-restore validation summary, **Merge** vs **Replace** mode selection). | Validates schema version & integrity before mutating database; reports exact error if password is wrong or file is corrupted. |
| 16 | **AppUpdateScreen** | Manual & startup update check against configured release manifest URL. Displays current version, latest version, formatted Release Notes, APK size, SHA-256 verification status, Download button (explicit user approval), Signing Certificate verification check, and System Installer handoff. | Offline / up-to-date / checksum mismatch error states clearly handled. |
| 17 | **Key Dialogs & Sheets** | `ManualProgressDialog`, `DurationTimerBottomSheet` (live foreground-safe chronometer + manual time entry), `SkipReasonDialog`, `HabitQuickActionsSheet` (Complete, Add Progress, Skip, Pause, Edit, Delete with Undo snackbar), `JoinSocialChallengeDialog`, `LinkHabitPrivacyDialog`. | All destructive actions require confirmation or offer immediate Undo snackbar. |

---

## 5. Android Widgets (Jetpack Glance)

1. **Small Widget (`2×2`):**
   - Displays today's circular completion ring (`X/Y done`), current best active streak badge, and 1–2 top pending habits with direct checkbox tap-to-complete.
   - **Locked Mode:** When Biometric Lock is enabled and app is locked, shows HabitzTrackz icon + lock icon + `"App Locked — Tap to open"`.
2. **Large Widget (`4×3` / resizable):**
   - Header with date, completion percentage bar, and quick refresh/add button.
   - Scrollable Glance `LazyColumn` of today's habits showing status indicator, progress text (e.g., `1.5 / 2.0 L`), and one-tap increment (`+`) or complete (`✓`) action buttons that update Room via `ActionCallback` and trigger immediate widget state refresh.
   - **Locked Mode:** Generic locked surface hiding all personal habit names and metrics.
3. **Widget Configuration Activity:** Allows configuring theme (System/Light/Dark), filter (All Today / Pending Only / Specific Category), and compact vs comfortable density.

---

## 6. Architecture, Database Schema & V1.1 Forward Compatibility

### 6.1 Clean Architecture Layers
- **`domain/`**: Pure Kotlin models (`Habit`, `HabitSchedule`, `HabitRecord`, `StreakSummary`, `AnalyticsReport`, `Achievement`, `Challenge`) and stateless testable engines (`ScheduleEngine`, `StreakEngine`, `AnalyticsEngine`, `AchievementEngine`, `ChallengeProgressEngine`). Zero Android UI dependencies.
- **`data/`**: Room database (`HabitzDatabase`, version 1, `exportSchema = true`, explicit `Migration` registry), DataStore (`UserPreferencesDataStore`), Retrofit + Kotlin Serialization (`SocialChallengeApi`, `AppUpdateApi`), encrypted backup serializer (`BackupManager` + `BackupCrypto`), and repository implementations.
- **`feature/`**: Jetpack Compose screens + Hilt `@HiltViewModel` classes exposing immutable `StateFlow<UiState>` collected with `collectAsStateWithLifecycle()`.
- **`alarm/` & `worker/` & `widget/`**: Android system integrations (`AlarmManager`, `WorkManager`, `GlanceAppWidget`, `BiometricPrompt`).

### 6.2 Room Database Entities (V1.0)
1. `local_profile` — Single row (`id = 1`): displayName, photoPath, anonymousSocialId, socialDisplayName, onboardingCompleted, createdAt.
2. `habits` — Core habit metadata: id, name, description, type, category, groupName, iconName, colorHex, customImagePath, targetValue, unit, priority, startDate, isPaused, pausedFromDate, isArchived, skipBehavior, autoComplete, retainAboveTarget, allowNegativeLimit, createdAt, updatedAt.
3. `habit_schedule_versions` — Versioned schedules (`habitId`, `effectiveFromDate`, `scheduleType`, `weekdaysMask`, `weeklyTargetCount`, `intervalDays`, `specificDatesJson`, `targetValueSnapshot`) so historical edits never corrupt past records.
4. `habit_records` — Unique `(habitId, dateIso)`: status (`PENDING`, `COMPLETED`, `PARTIAL`, `SKIPPED`, `MISSED`, `PAUSED`), progressValue, targetValueSnapshot, habitTypeSnapshot, note, completedAtEpochMs, updatedAtEpochMs.
5. `habit_reminders` — Multiple per habit: id, habitId, hour, minute, soundUri, vibrate, snoozeMinutes, repeatCount, repeatIntervalMinutes, isAlarmStyle, overrideQuietHours, isEnabled.
6. `journal_entries` — Unique `dateIso`: id, dateIso, content, mood, tagsJson, photoPathsJson, createdAt, updatedAt.
7. `achievements` — Built-in V1.0 achievements: id, code, category, title, description, targetValue, currentProgress, isUnlocked, unlockedAtEpochMs, isCustom (reserved `false` in V1.0 for V1.1 custom achievements).
8. `personal_challenges` — id, title, description, templateCode, linkedHabitId, goalType, targetValue, currentValue, startDateIso, endDateIso, status, completedAtEpochMs.
9. `social_challenges_cache` — Local offline cache of joined/created social challenges (serverId, inviteCode, title, description, isCreator, linkedHabitId, status, startDateIso, endDateIso, myProgressPercent, participantsJson, joinRequestsJson, lastSyncedAt).
10. `dashboard_layout_config` — Persisted template ID & ordered section/widget slots JSON (designed cleanly so V1.1 drag-and-drop editor extends the same schema without destructive migration).

### 6.3 V1.1 Forward-Compatibility Hooks
- `dashboard_layout_config` already stores ordered JSON section definitions so V1.1's drag-and-drop editor works seamlessly on existing user data.
- `achievements` includes `isCustom: Boolean = false` and `ruleJson: String? = null` columns ready for V1.1 custom achievements.
- `AnalyticsExportService` abstracts export format (`ExportFormat.CSV` implemented in V1.0; `PDF` cleanly extensible in V1.1).
- `UserPreferences` reserves cleanly versioned schema for optional V1.1 gamification points/levels toggle without touching core streak/completion logic.

---

## 7. Backend & Promotional Website Architecture

### 7.1 FastAPI + PostgreSQL Backend (`backend/`)
- Strict separation from personal habit data: stores **only** anonymous participant UUIDs, display names, challenge metadata, invite codes, join requests, and numeric progress percentages (`0.0–100.0`).
- Endpoints:
  - `POST /api/v1/challenges` — Create social challenge, returns invite code & creator token.
  - `GET /api/v1/challenges/by-code/{invite_code}` — Preview challenge metadata.
  - `POST /api/v1/challenges/{challenge_id}/join-requests` — Submit join request with anonymous ID + display name.
  - `POST /api/v1/challenges/{challenge_id}/join-requests/{request_id}/decision` — Creator approves/rejects request.
  - `DELETE /api/v1/challenges/{challenge_id}/participants/{participant_id}` — Creator removes participant or participant leaves.
  - `PUT /api/v1/challenges/{challenge_id}/progress` — Participant pushes progress percentage (`0–100`).
  - `GET /api/v1/challenges/{challenge_id}` — Fetch challenge status, leaderboard, and (for creator) pending join requests.
  - `POST /api/v1/challenges/{challenge_id}/terminate` — Creator terminates challenge early while retaining final results.
  - `GET /api/v1/updates/latest` — Returns latest APK release metadata (`versionCode`, `versionName`, `releaseNotes`, `apkUrl`, `sha256`, `signingCertSha256`, `minSdk`).

### 7.2 Promotional Website (`website/`, Vercel-ready)
- Static/SPA React + Vite application deployed on Vercel (`vercel.json` SPA rewrites).
- Pages: Home, About, Features, Screenshots, APK Download, Release Notes, Contact, Privacy Policy, Terms of Use.
- Zero web habit tracker, zero accounts, zero personal data sync.
