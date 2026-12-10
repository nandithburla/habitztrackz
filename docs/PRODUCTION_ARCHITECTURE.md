# HabitzTrackz — Production Architecture

```
                         ┌──────────────────────────── GitHub ─────────────────────────────┐
  developer ── git push ─▶  repo (public)  ── Actions: CI · release · deploy · monitoring    │
                         │        │                                                          │
                         │        └─▶ Releases: HabitzTrackz-vX.apk · .sha256 ·              │
                         │                      update-manifest.json                         │
                         └───────────┬───────────────────────┬─────────────────┬──────────────┘
                                     │ Git integration       │ Git integration │
                                     ▼                       ▼                 │
                     ┌──────────────────────┐  ┌────────────────────────┐      │
                     │ Vercel (Hobby)       │  │ Render (Free web svc)  │      │
                     │ website (static SPA) │  │ FastAPI challenge API  │      │
                     │ /releases.json       │  │ /health /health/ready  │      │
                     └──────────▲───────────┘  └───────────┬────────────┘      │
                                │ browse                    │ TLS (sslmode=require)
                                │                           ▼                  │
                          visitors                ┌────────────────────┐      │
                                                  │ Neon Postgres (Free)│      │
  Android app ── social challenges (https) ──────▶│ social_* tables     │      │
       │                                          └────────────────────┘      │
       └── update check: releases/latest/download/update-manifest.json ◀──────┘
           APK download: releases/download/vX.Y.Z/HabitzTrackz-vX.Y.Z.apk
```

## Components
| Component | Host | Why this host | Data held |
|---|---|---|---|
| Android app | User devices (sideloaded APK) | Direct distribution, as the product brief requires | Everything personal, on the device only |
| APK and update manifest | GitHub Releases | Free, versioned and immutable assets over a CDN; stable `latest/download` URLs | Public release files only |
| Website | Vercel Hobby | Free static hosting with HTTPS and custom headers | No user data; static files only |
| Challenge API | Render free web service | See the comparison below | Stateless; data lives in Postgres |
| Database | Neon Free | Serverless Postgres, scale to zero, point-in-time restore | Social challenge rows only, purged 7 days after each challenge ends |

AWS is not used anywhere.

## Render vs Railway (backend host decision)
| | Render Free | Railway |
|---|---|---|
| Cost | $0, no card needed for a free web service | Free trial credit only. After the trial, the Hobby plan (about $5/month) is needed to keep running |
| Limits | 750 instance-hours/month per workspace. Spins down after 15 min idle (cold start about 1 min). Ephemeral filesystem | Usage-based |
| Infra as code | `render.yaml` Blueprint | `railway.json` |
| Deploy control | GitHub integration deploys `main` when `backend/` changes; `main` only takes PRs that passed CI; Actions confirms the live commit | Similar |

**Decision: Render Free.** It is the only option that runs indefinitely at $0, which fits the instruction not to incur charges without approval. The cost is the cold start: the first challenge request after 15 minutes idle takes about 30–60 s. The app shows a loading state and retries, and social features are not latency-sensitive. If you later approve about $7/month, Render Starter removes spin-down with no code change.

## Free-tier limits that matter
| Service | Limit (Dec 2026) | Expected HabitzTrackz usage |
|---|---|---|
| Neon Free | 100 compute-unit hours per project per month. 1 GB storage per project. 5 GB egress. Hitting a limit suspends compute until the next billing cycle. Scales to zero after 5 min idle. 6-hour restore window | Tiny: rows are a few hundred bytes and purged after 7 days |
| Render Free | 750 instance-hours/month. 512 MB RAM, 0.1 CPU. Spins down when idle | One service, well within limits |
| Vercel Hobby | Personal and **non-commercial** use. 100 GB bandwidth/month | Static site of about 250 KB |
| GitHub | Public repos: unlimited Actions minutes on standard runners, free Releases | APK of a few MB per release |

> ⚠️ **Vercel Hobby is non-commercial.** If HabitzTrackz starts earning money, move the website to Vercel Pro (paid) or to a free host that permits commercial use, such as Cloudflare Pages or GitHub Pages. The site is a plain static build in `website/dist`, so moving it is simple.

> ⚠️ **The repository must be public** for anonymous APK and manifest downloads from GitHub Releases. If you want the source private, create a second public repository used only for releases, and set `-Phabitz.githubRepo` and the release workflow's `gh release` target to that repository.

## Data flow and privacy
- Personal data never leaves the device. Social challenges send only the challenge title and dates, a display name, and one percentage per day.
- Update checks fetch a static JSON file from GitHub, with no identifiers. Checks run once per app launch (this can be turned off in Settings) or when the user taps "Check now".
- The website has no cookies and no analytics.

## Monitoring (privacy-preserving)
- `monitoring.yml` runs every 6 hours. It checks the backend `/health/ready` (database and migrations), the site, `/releases.json` and the update manifest. If a run fails, GitHub emails the repository owner.
- Render and Neon dashboards show metrics and logs. Logs contain route templates and status codes only.
- There is no crash or analytics SDK in the app, by design. Users report problems through GitHub Issues.

## Scaling path (no code changes)
1. Render Starter (paid) gives an always-on API.
2. With more instances, move the rate limiter to a shared store such as Redis or Postgres.
3. Neon Launch (paid) gives more compute and a longer restore window.
