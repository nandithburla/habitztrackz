# HabitzTrackz — Security Audit

This document covers the scope, the threat model, the controls in place, and the residual risks. Individual findings and their fixes are listed in [PROJECT_AUDIT.md](PROJECT_AUDIT.md).

## Threat model
| Asset | Threats considered |
|---|---|
| Personal habit data, journal and photos (on device) | Device theft or shoulder-surfing, other apps, backup files leaking, malicious backup files |
| App integrity / update channel | A tampered or substituted APK, URL injection in the manifest, downgrades, a compromised website |
| Social challenge data (server) | Impersonating participants, enumerating invites, spam or abuse, inflating progress, data retention |
| Release signing key | Leaked from the repo, CI logs or the developer machine |
| Infrastructure credentials | Leaked through commits, logs or the website bundle |

## Android
| Control | Implementation |
|---|---|
| App lock | AndroidX Biometric with device-credential fallback, using API-correct authenticators. The app is locked at every process start. Relock grace period: 0, 30, 60 or 300 s, failing closed if the clock goes backwards. Content is composed only after unlock. An opaque lock screen covers the app on relock. |
| Screen privacy | Screenshots are allowed by default. The optional "Block screenshots" setting turns on `FLAG_SECURE`, which blocks screenshots, screen recording and Recents thumbnails. Widgets show a generic locked view when the lock is on and the app is locked or in the background. |
| Keystore | AES-256-GCM key `habitztrackz_social_credentials_v1`, non-exportable, randomized IVs. It encrypts participant tokens and the external-backup password. |
| Backups | HTZENC2: PBKDF2-HMAC-SHA256 at 310k iterations, AES-256-GCM, magic prefix bound as AAD, minimum 8-character password. Copies to external folders are always encrypted. Imports are capped at 150 MB, 20 MB per photo, and bounded item counts. Structure is validated before writing. Photo names are whitelisted and checked against a canonical path. Image magic bytes are checked. |
| Network | `network_security_config`: system CAs only, cleartext disabled. Social API base URL must be https (enforced at build time). Logging interceptor runs only in debug builds and redacts the token header. |
| Updates | See [APP_UPDATE_SYSTEM.md](APP_UPDATE_SYSTEM.md): pinned certificate, GitHub-Releases-only URLs, HTTPS-only redirects (GitHub serves assets from its CDN), manifest capped at 256 KB, SHA-256, package, versionCode and minSdk checks, signer equality with the installed app, user-confirmed PackageInstaller session, no silent install. |
| Build | R8 minify, `isDebuggable=false`, `Log.v/d/i` stripped, APK Signature Scheme v3 (verified by all API 28+ devices; v1 and v2 are unnecessary). Signing values come only from environment variables. Debug builds use the `.debug` suffix, so they can never update a release install. |
| Permissions | INTERNET and ACCESS_NETWORK_STATE (social challenges and update checks), POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM, VIBRATE and WAKE_LOCK (reminders), RECEIVE_BOOT_COMPLETED (reschedule reminders after reboot), REQUEST_INSTALL_PACKAGES (updates the user starts), USE_BIOMETRIC (merged from AndroidX Biometric). There is no location, contacts, camera, microphone or broad storage permission. Photos and backup folders go through system pickers and SAF. |

## Backend
Each of the 20 backend requirements is listed below with how it is met.

| Requirement | Implementation |
|---|---|
| 1. No credentials in code | All configuration comes from environment variables (`app/config.py`). `.env*` is gitignored. Render values use `sync: false`. |
| 2. High-entropy invites | 12 characters from a 31-symbol alphabet (about 59 bits). Stored as SHA-256 hashes and sent in the POST body, never in the URL. |
| 3. Hashed tokens | 256-bit `token_urlsafe` tokens, stored as SHA-256 hashes. Comparison happens through a unique-index lookup on the hash. |
| 4. Authorization | Every endpoint after creation needs `X-Participant-Token`. Roles are CREATOR, PARTICIPANT and PENDING, each with its own allowed operations. Wrong or missing tokens get a 404, which hides whether the challenge exists. |
| 5. Approval and removal | Only the creator can approve or reject a request or remove a member. Participants can leave. Pending requesters can withdraw. The creator must transfer the role before leaving. |
| 6. Expiry | Challenges end at end_date + 1 day (UTC) or on termination. Results stay readable for 7 days, then are purged. |
| 7. Rate limiting | Sliding window per client IP, honoring a configured number of trusted proxy hops. Limits per 60 s: create 5, invite lookup 20, join 10, everything else 120. |
| 8. Validation | Pydantic models enforce length limits and strip control characters. Dates are validated, with a maximum duration of 365 days. Participants are capped at 50 and pending requests at 100. |
| 9. Duplicate and backdated progress | `UNIQUE(participant_id, day)` returns 409. The accepted window is [today − 1, today + 1]. A day earlier than the last submission is rejected. |
| 10. One contribution per day | Enforced by the same unique constraint; the app also syncs at most once per day. |
| 11. Leaderboard | Ranked server-side by progress, ties share a rank. Shows display names only, and only to approved participants: pending and rejected requesters see the summary and their own status. |
| 12. Termination | Creator-only. Sets `ended_at` and `purge_after`. |
| 13. Creator transfer | Creator-only, to an approved participant. |
| 14. 7-day retention | `purge_after = ended_at + 7 days`. Maintenance runs lazily, at most every 10 minutes. |
| 15. Migrations | Alembic. The start command runs `alembic upgrade head`. CI verifies upgrade, check and downgrade on PostgreSQL 18. |
| 16. Backups | Neon's restore window, plus a daily GPG-encrypted (AES-256) `pg_dump` artifact kept 30 days. |
| 17. Error handling | Generic 500 responses. 422 responses do not echo input. No stack traces in production. |
| 18. HTTPS | Render terminates TLS. In production the app rejects `X-Forwarded-Proto: http` and sends HSTS. |
| 19. CORS | Disabled by default; the app does not need it. When enabled, production accepts only explicit https origins. |
| 20. Logs | Method, route template, status and duration only. No tokens, bodies, invite codes or IPs. |

## Website
- Security headers on Vercel: HSTS with preload, a strict CSP (`script-src 'self'`, `frame-ancestors 'none'`), nosniff, X-Frame-Options DENY, Referrer-Policy, a restrictive Permissions-Policy, and COOP.
- No third-party scripts, analytics or cookies.
- The download link is accepted only if it matches `https://github.com/<owner>/<repo>/releases/download/…`. This is checked both in the page and in CI.

## Secrets handling
| Secret | Where it lives |
|---|---|
| Release keystore and its passwords | Outside the repo in `%USERPROFILE%\.habitztrackz-release\` (file ACL restricted to your user) and in GitHub Actions secrets. During a release run it is decoded into `$RUNNER_TEMP` and deleted in an `always()` step. |
| Database URL | Render environment variable (`sync: false`), plus the `BACKUP_DATABASE_URL` secret. |
| Deploy hook and Vercel token | GitHub secrets, scoped to the `production` environment. |

Workflows never `echo` secrets, and GitHub masks secret values in logs.

## Residual risks (accepted for V1.0)
1. **Honor-based progress.** Clients self-report percentages, and a modified client can lie. This is stated in the Terms.
2. **The rate limiter is in memory** on a single instance and resets when the service restarts. That is acceptable on the free tier. If the API scales out, use a shared store.
3. **The signing key is a single point of trust.** If it is lost, existing installs cannot be updated: users must uninstall, which deletes their data unless they exported a backup. Keep two offline copies (see [ANDROID_RELEASE.md](ANDROID_RELEASE.md)).
4. **Losing the participant token** (for example after a factory reset) loses access to that challenge. This follows from having no accounts, and is by design.
5. **Rooted devices** can read app-private storage. The lock protects against casual access, not root.
6. **GitHub as distribution host.** If the GitHub account were compromised, an attacker could publish a manifest. The pinned certificate still blocks installing any APK that is not signed with the release key.
