import { useEffect, useState } from 'react'

const PAGES = [
  { id: 'home', label: 'Home', path: '/' },
  { id: 'about', label: 'About', path: '/about' },
  { id: 'features', label: 'Features', path: '/features' },
  { id: 'screenshots', label: 'Screenshots', path: '/screenshots' },
  { id: 'download', label: 'Install Guide', path: '/download' },
  { id: 'releases', label: 'Release Notes', path: '/release-notes' },
  { id: 'contact', label: 'Contact', path: '/contact' },
  { id: 'privacy', label: 'Privacy Policy', path: '/privacy' },
  { id: 'terms', label: 'Terms of Use', path: '/terms' },
]

function resolvePageFromPath(pathname) {
  const clean = pathname.replace(/\/+$/, '') || '/'
  const found = PAGES.find((p) => p.path === clean)
  return found ? found.id : 'home'
}

function BrandLogo() {
  return (
    <svg width="30" height="30" viewBox="0 0 108 108" aria-hidden="true">
      <rect width="108" height="108" rx="26" fill="#0E1F1C" />
      <rect x="30" y="34" width="12" height="44" rx="6" fill="#10B981" />
      <rect x="36" y="53" width="36" height="12" rx="6" fill="#34D399" />
      <rect x="62" y="26" width="12" height="52" rx="6" fill="#2DD4BF" />
      <circle cx="54" cy="28" r="5.5" fill="#F59E0B" />
    </svg>
  )
}

export default function App() {
  const [page, setPage] = useState(() => resolvePageFromPath(window.location.pathname))
  const releases = useReleases()
  const latest = releases.status === 'ok' && isPublishableRelease(releases.data?.latest) ? releases.data.latest : null

  useEffect(() => {
    const onPop = () => setPage(resolvePageFromPath(window.location.pathname))
    window.addEventListener('popstate', onPop)
    return () => window.removeEventListener('popstate', onPop)
  }, [])

  const navigate = (pageId) => {
    const target = PAGES.find((p) => p.id === pageId) || PAGES[0]
    window.history.pushState({}, '', target.path)
    setPage(target.id)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  return (
    <div>
      <header className="navbar">
        <div className="container nav-inner">
          <button className="brand" onClick={() => navigate('home')}>
            <BrandLogo />
            Habitz<span>Trackz</span>
          </button>
          <nav className="nav-links" aria-label="Main navigation">
            {PAGES.slice(0, 7).map((p) => (
              <button
                key={p.id}
                className={`nav-btn ${page === p.id ? 'active' : ''}`}
                onClick={() => navigate(p.id)}
              >
                {p.label}
              </button>
            ))}
            {latest && (
              <a className="nav-btn nav-download" href={LATEST_APK} rel="noopener">
                Download APK
              </a>
            )}
          </nav>
        </div>
      </header>

      <main className="container">
        {page === 'home' && <HomePage navigate={navigate} latest={latest} />}
        {page === 'about' && <AboutPage />}
        {page === 'features' && <FeaturesPage />}
        {page === 'screenshots' && <ScreenshotsPage />}
        {page === 'download' && <DownloadPage releases={releases} />}
        {page === 'releases' && <ReleaseNotesPage releases={releases} />}
        {page === 'contact' && <ContactPage releases={releases} />}
        {page === 'privacy' && <PrivacyPage />}
        {page === 'terms' && <TermsPage />}
      </main>

      <footer className="footer">
        <div className="container footer-inner">
          <div>
            <strong>HabitzTrackz</strong> · Native Android Habit Tracker (API 28+) · 100% Offline-First
          </div>
          <div className="footer-links">
            {latest && (
              <a className="nav-btn" href={LATEST_APK} rel="noopener">Download APK</a>
            )}
            <button className="nav-btn" onClick={() => navigate('privacy')}>Privacy Policy</button>
            <button className="nav-btn" onClick={() => navigate('terms')}>Terms of Use</button>
            <button className="nav-btn" onClick={() => navigate('releases')}>Release Notes</button>
            <button className="nav-btn" onClick={() => navigate('contact')}>Contact</button>
          </div>
        </div>
      </footer>
    </div>
  )
}

function HomePage({ navigate, latest }) {
  return (
    <>
      <section className="hero">
        <div>
          <div className="pill">Android 9.0+ · 3 apps in one · Offline-First · Zero Accounts</div>
          <h1>Momentum, crafted calmly on your device.</h1>
          <p className="lead">
            HabitzTrackz is three apps in one: a habit tracker, a nutrition tracker and a workout tracker.
            Switch between them from the top of the screen. No mandatory registration, no cloud lock-in, no clutter—just
            fast, reliable daily progress.
          </p>
          <div className="cta-row">
            {latest ? (
              <a className="btn btn-primary" href={LATEST_APK} rel="noopener">
                Download APK
              </a>
            ) : (
              <button className="btn btn-primary" onClick={() => navigate('download')}>
                Download APK
              </button>
            )}
            <button className="btn btn-secondary" onClick={() => navigate('features')}>
              Explore Features
            </button>
          </div>
        </div>

        <div className="phone-frame" aria-label="HabitzTrackz mobile dashboard preview">
          <div className="phone-header">
            <span>Today · Detailed Mode</span>
            <span style={{ color: '#fbbf24', fontWeight: 700 }}>🔥 21 streak</span>
          </div>
          <div className="mock-ring">
            <div className="ring-circle"><div className="ring-inner">80%</div></div>
            <div>
              <strong>4 of 5 habits done</strong>
              <div style={{ fontSize: '0.84rem', color: '#94a8a2' }}>1 remaining today · Local only</div>
            </div>
          </div>
          <div className="mock-habit">
            <span>Morning Mobility · 15 min</span>
            <span className="badge badge-done">Completed</span>
          </div>
          <div className="mock-habit">
            <span>Hydration · 6 / 8 cups</span>
            <span className="badge badge-partial">Partial</span>
          </div>
          <div className="mock-habit">
            <span>Deep Work · 45 / 45 min</span>
            <span className="badge badge-done">Completed</span>
          </div>
          <div className="mock-habit">
            <span>No Late Caffeine</span>
            <span className="badge badge-amber">Active</span>
          </div>
        </div>
      </section>

      <section className="page-section">
        <h2>Three apps in one</h2>
        <div className="grid">
          <div className="card">
            <h3>✅ Habit tracker</h3>
            <p>Daily habits, schedule-aware streaks, reminders and full-screen alarms, calendar, insights and a voice assistant.</p>
          </div>
          <div className="card">
            <h3>🍽️ Nutrition</h3>
            <p>Daily calorie and protein targets, calculated or your own. Send a photo of your plate and the assistant works out the calories; you check and save. Log your weight and see if you&apos;re on track.</p>
          </div>
          <div className="card">
            <h3>🏋️ Workout tracker</h3>
            <p>A ready Push / Pull / Legs / Upper / Lower split you can edit. Log sets or paste your gym notes, and see last time&apos;s numbers, personal bests and which lifts are ready for more weight.</p>
          </div>
        </div>
        <p className="lead" style={{ marginTop: '1rem' }}>
          Each app sends its own notifications, labelled with its name, so you always know where a reminder comes from.
        </p>
      </section>

      <section className="page-section">
        <h2>Why people switch to HabitzTrackz</h2>
        <div className="grid">
          <div className="card">
            <h3>Strictly Local-First</h3>
            <p>Your habits, schedules, analytics, and journal entries live in your phone&apos;s Room SQLite database. Works completely offline on flights, commutes, and forever.</p>
          </div>
          <div className="card">
            <h3>Schedule-Aware Streaks</h3>
            <p>A Monday/Wednesday/Friday routine never loses its streak on Tuesday. Supports pause windows, skip rules, custom day boundaries, and versioned schedule edits.</p>
          </div>
          <div className="card">
            <h3>Biometric &amp; Encrypted Vault</h3>
            <p>Lock the app with fingerprint or device PIN, hide habit names on lock-screen notifications, auto-lock widgets, and export AES-256-GCM password-encrypted JSON backups.</p>
          </div>
          <div className="card">
            <h3>Honour-Based Social Challenges</h3>
            <p>Optional online challenges using an anonymous ID and display name. Link one local habit—only its numeric progress percentage is ever transmitted.</p>
          </div>
        </div>
      </section>
    </>
  )
}

function AboutPage() {
  return (
    <section className="page-section">
      <div className="pill">About HabitzTrackz</div>
      <h1>Built for people who own their data.</h1>
      <p className="lead">
        Most modern habit apps gate basic features behind mandatory sign-ups, subscription dark patterns, and cloud telemetry. HabitzTrackz takes the opposite approach: native Android speed, thoughtful design, and absolute local ownership.
      </p>
      <div className="grid">
        <div className="card">
          <h3>Product Philosophy</h3>
          <p>Offline-first by architecture, simple for beginners on day one, and deeply configurable when your routines evolve. One local profile per device—no web dashboard, no account system, and no hidden cloud sync.</p>
        </div>
        <div className="card">
          <h3>Native Android Engineering</h3>
          <p>Crafted in Kotlin with Jetpack Compose, Material 3, Room SQLite, DataStore, Hilt, AlarmManager, WorkManager, AndroidX Biometric, and Jetpack Glance widgets supporting Android 9.0 (API 28) and above.</p>
        </div>
        <div className="card">
          <h3>Transparent Roadmap (V1.0 → V1.1)</h3>
          <p>V1.0 ships the complete offline tracker, CSV reports, built-in achievements, and social challenges. V1.1 will add a full drag-and-drop dashboard editor, custom achievements, PDF reports, and optional gamification points while preserving 100% of V1.0 data.</p>
        </div>
      </div>
    </section>
  )
}

function FeaturesPage() {
  const items = [
    ['Three Apps in One', 'Habit tracker, Nutrition and Workout tracker. Tap the app name at the top to switch; each keeps its own tabs and notifications.'],
    ['Nutrition', 'Daily calories (Mifflin-St Jeor) or your own targets, protein/carbs/fat, meals, food and weigh-in logging, and weekly advice you can accept or ignore.'],
    ['Nutrition Assistant', 'Send a meal photo, a menu or plain text. It estimates calories and protein and tells you when the photo does not match the amounts you wrote. Nothing is saved until you tap Save.'],
    ['Workout Tracker', 'Push / Pull / Legs / Upper / Lower split you can edit, set-by-set logging, last-time numbers, personal bests, rest timer and workout-day reminders.'],
    ['Workout Assistant', 'Paste your gym notes and get clean sets, with left/right sides and drop sets understood. See weekly sets per muscle and when to go heavier.'],
    ['Habit Assistant', 'Say or type "remind me to drink water at 8 AM". The assistant asks only for the habit name and reminder time, then sets everything up. Customize colour, icon and more later.'],
    ['5 Habit Types', 'Yes/No, measurable targets, timed durations, quit habits and daily limits.'],
    ['Flexible Schedules', 'Every day, chosen weekdays, weekly targets, intervals or specific dates. Changing a target never rewrites your past history.'],
    ['Reminders & Alarms', 'Several reminders per habit, alarm-style alerts, snooze, quiet hours, and automatic cancellation once you are done.'],
    ['Calendar & Heatmaps', 'Weekly, monthly and yearly views. Tap any day for its summary and journal entry.'],
    ['Analytics & CSV Export', 'Completion rates over scheduled days only, 30-day trends, weekday patterns and CSV export.'],
    ['Private Journal', 'Daily reflections, moods, tags, habit notes and photos, stored on your phone.'],
    ['Home-Screen Widgets', 'Compact and daily-list widgets with one-tap check-ins. They hide their content while the app is locked.'],
    ['Encrypted Backups', 'Automatic daily backups, external-folder copies and password-encrypted exports (AES-256-GCM).'],
  ]
  return (
    <section className="page-section">
      <div className="pill">Complete Feature Set</div>
      <h1>Everything you need. Nothing you don&apos;t.</h1>
      <div className="grid">
        {items.map(([title, desc]) => (
          <div className="card" key={title}>
            <h3>{title}</h3>
            <p>{desc}</p>
          </div>
        ))}
      </div>
    </section>
  )
}

function ScreenshotsPage() {
  const heatmapLevels = ['#1d262d', '#115e59', '#0f766e', '#14b8a6', '#2dd4bf']
  const pattern = [0,1,2,3,4,4,2,1,3,4,4,3,2,4, 2,3,4,4,3,1,0,2,4,4,3,4,4,3, 1,2,3,4,4,4,3,2,1,3,4,4,4,4]

  return (
    <section className="page-section">
      <div className="pill">Interface Gallery</div>
      <h1>Clean Material 3 design in Dark &amp; Light themes.</h1>
      <p className="lead">Consistent spacing, readable typography, zero visual clutter, and restrained feedback across every screen. (Illustrative previews of the app&apos;s screens.)</p>
      <div className="grid">
        <div className="card">
          <h3>Dashboard · Detailed Mode</h3>
          <p>Hero completion ring, active streak pill, upcoming reminders strip, and quick +/-/timer controls.</p>
          <div className="mock-ring" style={{ marginTop: 14 }}>
            <div className="ring-circle"><div className="ring-inner">86%</div></div>
            <div><strong>6 / 7 completed</strong><div style={{ fontSize: '0.82rem', color: '#94a8a2' }}>Top streak: 21 occurrences</div></div>
          </div>
        </div>
        <div className="card">
          <h3>Calendar &amp; 52-Week Heatmap</h3>
          <p>Color-coded daily completion intensity with instant tap-to-inspect daily summaries and journal links.</p>
          <div className="heatmap-demo">
            {pattern.map((lvl, idx) => (
              <div key={idx} className="hm-cell" style={{ background: heatmapLevels[lvl] }} />
            ))}
          </div>
        </div>
        <div className="card">
          <h3>Privacy-First Glance Widgets</h3>
          <p>One-tap home screen check-ins when unlocked; generic privacy shield when Biometric Lock is active.</p>
          <div className="mock-habit" style={{ marginTop: 14 }}>
            <span>🔒 HabitzTrackz Locked</span>
            <span className="badge badge-partial">Tap to unlock</span>
          </div>
        </div>
      </div>
    </section>
  )
}

const SUPPORT_EMAIL = (import.meta.env.VITE_SUPPORT_EMAIL || '').trim()

/** Always the newest APK: the release workflow points this redirect at each new release (see vercel.json). */
const LATEST_APK = '/apk'

/** Loads /releases.json, published by the tag-driven release workflow. */
function useReleases() {
  const [state, setState] = useState({ status: 'loading', data: null })
  useEffect(() => {
    let cancelled = false
    fetch('/releases.json', { cache: 'no-cache' })
      .then((r) => (r.ok ? r.json() : Promise.reject(new Error(`HTTP ${r.status}`))))
      .then((data) => { if (!cancelled) setState({ status: 'ok', data }) })
      .catch(() => { if (!cancelled) setState({ status: 'error', data: null }) })
    return () => { cancelled = true }
  }, [])
  return state
}

const RELEASE_URL_PREFIX = /^https:\/\/github\.com\/[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+\/releases\/download\//

function isPublishableRelease(r) {
  return Boolean(
    r && typeof r.apk_url === 'string' && RELEASE_URL_PREFIX.test(r.apk_url) && r.apk_url.endsWith('.apk') &&
    /^[0-9a-f]{64}$/.test(r.sha256 || '') && /^[0-9a-f]{64}$/.test(r.signing_cert_sha256 || '')
  )
}

function formatBytes(n) {
  if (!Number.isFinite(n) || n <= 0) return '—'
  return `${(n / (1024 * 1024)).toFixed(1)} MB`
}

function formatFingerprint(hex) {
  return (hex || '').toUpperCase().match(/.{2}/g)?.join(':') || ''
}

const ANDROID_NAMES = { 28: 'Android 9', 29: 'Android 10', 30: 'Android 11', 31: 'Android 12', 33: 'Android 13', 34: 'Android 14', 35: 'Android 15' }

function NotesList({ title, items }) {
  if (!items || items.length === 0) return null
  return (
    <>
      <h4 style={{ marginTop: 12 }}>{title}</h4>
      <ul style={{ marginLeft: 20, marginTop: 6, color: '#94a8a2', display: 'grid', gap: 6 }}>
        {items.map((x) => <li key={x}>{x}</li>)}
      </ul>
    </>
  )
}

function NoReleaseCard({ status }) {
  return (
    <div className="card" style={{ maxWidth: 680 }}>
      <h3>{status === 'loading' ? 'Loading release information…' : 'No public release yet'}</h3>
      {status !== 'loading' && (
        <p>
          The first signed release has not been published yet. The download button will appear here automatically
          once a verified release is available on GitHub Releases.
        </p>
      )}
    </div>
  )
}

function DownloadPage({ releases }) {
  const { status, data } = releases
  const latest = data?.latest
  const ready = status === 'ok' && isPublishableRelease(latest)
  return (
    <section className="page-section">
      <div className="pill">Direct APK Distribution</div>
      <h1>Download HabitzTrackz for Android</h1>
      <p className="lead">
        HabitzTrackz is distributed as a signed Android APK through GitHub Releases. The app can check for updates
        itself. Before Android&apos;s installer is opened, it verifies the file&apos;s SHA-256 checksum, package name
        and signing certificate, and it always asks you first.
      </p>
      {!ready ? <NoReleaseCard status={status} /> : (
        <div className="card" style={{ maxWidth: 720 }}>
          <h3>HabitzTrackz for Android · latest version</h3>
          <p style={{ marginBottom: 14 }}>
            Updated <strong>{latest.release_date}</strong> · Size <strong>{formatBytes(latest.apk_size_bytes)}</strong> ·
            Requires <strong>{ANDROID_NAMES[latest.min_sdk] || `API ${latest.min_sdk}`} (API {latest.min_sdk}) or newer</strong>
          </p>
          <div className="cta-row" style={{ marginBottom: 18 }}>
            <a className="btn btn-primary" href={LATEST_APK} rel="noopener">
              Download APK
            </a>
          </div>
          <p style={{ marginBottom: 6 }}>
            Share with friends: <strong>{window.location.origin}/apk</strong> always downloads the newest version.
          </p>
          <h3 style={{ marginTop: 16 }}>Install on your phone</h3>
          <ol style={{ marginLeft: 20, color: '#94a8a2', display: 'grid', gap: 6, marginBottom: 16 }}>
            <li>Open this page in <strong>Chrome</strong> on your Android phone. Links opened inside WhatsApp, Instagram or
              Telegram use their built-in browser, which often can&apos;t download apps: tap ⋮ and choose <em>Open in Chrome</em>.</li>
            <li>Tap the green <strong>Download</strong> button. If Chrome says the file might be harmful, tap <em>Download anyway</em>{' '}
              (Chrome shows this for every app that isn&apos;t from the Play Store).</li>
            <li>Tap <strong>Open</strong> when the download finishes, or open it from <em>Files › Downloads</em>.</li>
            <li>If Android asks, allow Chrome to <em>install unknown apps</em>, go back, and tap <strong>Install</strong>.</li>
          </ol>
          <p>
            Download not starting? Get it from the{' '}
            <a href={`https://github.com/${data.repository}/releases/latest`} rel="noopener">GitHub release page</a>{' '}
            (tap the <em>.apk</em> file under Assets).
          </p>
          <h3>Verify the download (optional)</h3>
          <p>SHA-256 checksum:</p>
          <div className="code-block" style={{ wordBreak: 'break-all' }}>{latest.sha256}</div>
          <p>Signing certificate (SHA-256). This never changes between releases:</p>
          <div className="code-block" style={{ wordBreak: 'break-all' }}>{formatFingerprint(latest.signing_cert_sha256)}</div>
          <p>
            On a computer: <code>sha256sum</code> (Linux/macOS) or <code>Get-FileHash</code> (Windows) on the downloaded file.
            The two values must match exactly.
          </p>
          <p>
            <strong>Updates:</strong> use <em>Settings › About &amp; updates</em> in the app. Updates install over the existing
            app and keep your data.
          </p>
        </div>
      )}
    </section>
  )
}

function ReleaseNotesPage({ releases: releaseState }) {
  const { status, data } = releaseState
  const releases = status === 'ok' ? (data?.releases || []).filter(isPublishableRelease) : []
  return (
    <section className="page-section">
      <div className="pill">Changelog</div>
      <h1>Release Notes</h1>
      {releases.length === 0 && <NoReleaseCard status={status} />}
      {releases.map((r, i) => (
        <div className="card" style={{ marginBottom: 18 }} key={r.version_code}>
          <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
            <h3>v{r.version_name} — {r.release_date}</h3>
            <span className={`badge ${i === 0 ? 'badge-done' : 'badge-partial'}`}>{i === 0 ? 'Latest' : 'Earlier update'}</span>
          </div>
          {r.mandatory && <p style={{ color: '#fbbf24' }}>Required update.</p>}
          {r.notes?.summary && <p style={{ marginTop: 8 }}>{r.notes.summary}</p>}
          <NotesList title="What's new" items={r.notes?.whats_new} />
          <NotesList title="Bug fixes" items={r.notes?.bug_fixes} />
          <NotesList title="Security improvements" items={r.notes?.security} />
          {i === 0 && (
            <div className="cta-row" style={{ marginTop: 14 }}>
              <a className="btn btn-primary" href={LATEST_APK} rel="noopener">Download APK</a>
            </div>
          )}
        </div>
      ))}

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <h3>Planned roadmap</h3>
          <span className="badge badge-amber">Upcoming</span>
        </div>
        <ul style={{ marginLeft: 20, marginTop: 10, color: '#94a8a2', display: 'grid', gap: 6 }}>
          <li>Full drag-and-drop custom dashboard editor.</li>
          <li>Custom user-defined achievements and unlock rules.</li>
          <li>Formatted PDF analytics reports.</li>
          <li>Optional gamification points and levels (100% opt-in).</li>
        </ul>
      </div>
    </section>
  )
}

function ContactPage({ releases }) {
  const { data } = releases
  const repo = typeof data?.repository === 'string' && /^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(data.repository) ? data.repository : null
  return (
    <section className="page-section">
      <div className="pill">Contact &amp; Support</div>
      <h1>Get in touch</h1>
      <p className="lead">
        Questions, bug reports or feedback about HabitzTrackz? This site has no tracking scripts and no contact form
        that stores your data.
      </p>
      <div className="card" style={{ maxWidth: 580, display: 'grid', gap: 12 }}>
        {repo && (
          <p>
            <strong>Bug reports &amp; feature requests:</strong>{' '}
            <a href={`https://github.com/${repo}/issues`} rel="noopener">github.com/{repo}/issues</a>
          </p>
        )}
        {SUPPORT_EMAIL && (
          <p><strong>Email:</strong> <a href={`mailto:${SUPPORT_EMAIL}`}>{SUPPORT_EMAIL}</a></p>
        )}
        {!repo && !SUPPORT_EMAIL && <p>Support contact details will be published with the first release.</p>}
        <p>
          Please include your Android version and the app version (<em>Settings › About &amp; updates</em>). Never send
          backup files, backup passwords or personal journal content.
        </p>
      </div>
    </section>
  )
}

function PrivacyPage() {
  return (
    <section className="page-section">
      <div className="pill">Privacy Policy</div>
      <h1>Privacy Policy</h1>
      <div className="card" style={{ display: 'grid', gap: 14 }}>
        <p><strong>Effective date:</strong> 25 December 2026</p>
        <p><strong>1. Offline-first personal storage:</strong> HabitzTrackz stores habit names, schedules, check-ins, streaks, analytics, journal entries, moods, tags and photos only on your Android device, in app-private storage. We do not collect, transmit or sell personal habit data.</p>
        <p><strong>2. No accounts, ads or telemetry:</strong> HabitzTrackz needs no account, email address, Google sign-in, advertising identifier, analytics or crash-reporting SDK.</p>
        <p><strong>3. Optional social challenges:</strong> These are used only if you create or join one. The app then sends the challenge title and dates, the display name you choose, and one progress percentage (0–100%) per day to the HabitzTrackz challenge server. Habit names, history, notes, journals and photos are never sent. Your access is a random token. The server stores only a one-way hash of it, and the app keeps the token encrypted with the Android Keystore. Challenge data is deleted 7 days after a challenge ends. The server sees your IP address while handling each request and briefly holds it in memory for abuse rate-limiting. It is never stored in the database.</p>
        <p><strong>4. Optional habit assistant:</strong> Used only if you open it and agree. Each request sends your messages, your device&apos;s local date and time, and the names and internal IDs of your habits to the HabitzTrackz server, which forwards them to an AI model through OpenRouter to understand your request. The reply comes back to your phone, which makes any change locally. HabitzTrackz does not store or log the content. OpenRouter and the model provider handle it under their own policies, so avoid sharing sensitive information. This assistant never sends history, notes, journal or photos. The server briefly holds your IP address in memory for rate-limiting.</p>
        <p><strong>5. Optional Nutrition and Workout assistants:</strong> Each is used only if you open it and agree. Nutrition sends your messages, the meal photos you attach, your local date and time, your targets, today&apos;s and yesterday&apos;s food, average weight, saved foods and plan notes. Workout sends your messages, local date and time, split, recent and best sets and plan notes. They go to the HabitzTrackz server, which forwards them to an AI model through OpenRouter. HabitzTrackz does not store or log the content, but the free model provider may keep it under its own policy, so photograph only your food and leave out personal details.</p>
        <p><strong>6. Update checks:</strong> The app can check for new versions. It downloads a public version file from GitHub Releases, which sends no personal data. You can turn automatic checks off in <em>Settings › About &amp; updates</em>. Downloads come from GitHub, which handles requests under its own privacy policy.</p>
        <p><strong>7. Backups:</strong> Automatic local backups stay in app-private storage, and Android deletes them if you uninstall the app or clear its data. Backups copied to a folder you choose are always encrypted with a password you set (AES-256-GCM). Manual exports are written only where you choose.</p>
        <p><strong>8. Service providers:</strong> The website is hosted on Vercel, the server on Render and its database on Neon. Assistant requests are processed through OpenRouter. These providers process connection data such as IP addresses to deliver their services.</p>
        <p><strong>9. Contact:</strong> See the Contact page.</p>
      </div>
    </section>
  )
}

function TermsPage() {
  return (
    <section className="page-section">
      <div className="pill">Terms of Use</div>
      <h1>Terms of Use</h1>
      <div className="card" style={{ display: 'grid', gap: 14 }}>
        <p><strong>1. APK Distribution:</strong> HabitzTrackz is distributed as a signed Android APK through its official GitHub Releases page, linked from this website. Updates are never installed silently and always require explicit user confirmation.</p>
        <p><strong>2. Your data:</strong> Your habits are stored only on your phone, so keep a backup before you uninstall the app, clear its data or switch phones.</p>
        <p><strong>3. Social challenges:</strong> Progress in online challenges is self-reported and not verified.</p>
        <p><strong>4. AI assistants:</strong> Replies are generated by an AI model and can be wrong. Calories and protein are estimates, and nothing in the app is medical advice. Check everything before you save it. The assistants have daily usage limits and may be unavailable at times.</p>
        <p><strong>5. Notifications &amp; Alarms:</strong> Reminder delivery relies on Android system permissions and device power management. Exact alarm delivery cannot be guaranteed across all OEM battery optimization modes.</p>
      </div>
    </section>
  )
}
