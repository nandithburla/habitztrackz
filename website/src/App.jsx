import React, { useEffect, useState } from 'react'

const PAGES = [
  { id: 'home', label: 'Home', path: '/' },
  { id: 'about', label: 'About', path: '/about' },
  { id: 'features', label: 'Features', path: '/features' },
  { id: 'screenshots', label: 'Screenshots', path: '/screenshots' },
  { id: 'download', label: 'APK Download', path: '/download' },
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
          </nav>
        </div>
      </header>

      <main className="container">
        {page === 'home' && <HomePage navigate={navigate} />}
        {page === 'about' && <AboutPage />}
        {page === 'features' && <FeaturesPage />}
        {page === 'screenshots' && <ScreenshotsPage />}
        {page === 'download' && <DownloadPage />}
        {page === 'releases' && <ReleaseNotesPage />}
        {page === 'contact' && <ContactPage />}
        {page === 'privacy' && <PrivacyPage />}
        {page === 'terms' && <TermsPage />}
      </main>

      <footer className="footer">
        <div className="container footer-inner">
          <div>
            <strong>HabitzTrackz</strong> · Native Android Habit Tracker (API 28+) · 100% Offline-First
          </div>
          <div className="footer-links">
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

function HomePage({ navigate }) {
  return (
    <>
      <section className="hero">
        <div>
          <div className="pill">Android 9.0+ · Offline-First · Zero Accounts</div>
          <h1>Momentum, crafted calmly on your device.</h1>
          <p className="lead">
            HabitzTrackz is a native Kotlin &amp; Jetpack Compose Android habit tracker built for privacy and precision.
            No mandatory registration, no cloud lock-in, no clutter—just fast, reliable daily progress.
          </p>
          <div className="cta-row">
            <button className="btn btn-primary" onClick={() => navigate('download')}>
              Download APK (v1.0.0)
            </button>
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
    ['5 Habit Types', 'Track Yes/No checklists, measurable numerical targets, timed durations with built-in timer, Quit/Avoid habits, and daily Limit habits.'],
    ['3 Dashboard Views', 'Switch effortlessly between Minimal, Detailed, and Customizable Templates (Focus Grid, Priority Flow, Compact List).'],
    ['Smart Schedule Versioning', 'Daily, selected weekdays, weekly target frequencies, repeat intervals, specific dates, and custom habit-day boundaries. Editing future targets never rewrites past history.'],
    ['Calendar & Yearly Heatmaps', 'Explore weekly, monthly, and 52-week consistency heatmaps. Tap any day for a full daily summary and direct journal access.'],
    ['Meaningful Analytics & CSV', 'Completion rates computed strictly over eligible scheduled occurrences, 30-day trends, weekday adherence bars, monthly comparisons, and RFC-4180 CSV export.'],
    ['Private Daily Journal', 'Capture daily reflections, mood check-ins, custom tags, habit-specific notes, and locally compressed photos with clear storage visibility.'],
    ['Precision Reminders & Alarms', 'Multiple reminders per habit, snooze (5/10/15/30 min), repeat counts, quiet hours, important overrides, and automatic cancellation once completed.'],
    ['Glance Home Widgets', 'Small (2×2) and Large (4×3) interactive widgets with direct check-ins—automatically switching to a generic locked card when Biometric Lock is active.'],
    ['AES-256 Encrypted Backups', 'Automatic daily local backups (retaining latest 7), external Storage Access Framework folder sync, optional photos, and validated Merge or Replace restores.'],
  ]
  return (
    <section className="page-section">
      <div className="pill">V1.0 Complete Feature Set</div>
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
      <p className="lead">Consistent spacing, readable typography, zero visual clutter, and restrained feedback across every screen.</p>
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

function DownloadPage() {
  return (
    <section className="page-section">
      <div className="pill">Direct APK Distribution</div>
      <h1>Download HabitzTrackz for Android</h1>
      <p className="lead">
        Distributed directly as a signed Android APK—no app store tracking required. Built-in update checks verify both SHA-256 and signing certificates before handing off to Android&apos;s PackageInstaller.
      </p>
      <div className="card" style={{ maxWidth: 680 }}>
        <h3>HabitzTrackz v1.0.0 (Universal Android APK)</h3>
        <p style={{ marginBottom: 14 }}>
          Minimum Android version: <strong>Android 9.0 (API 28)</strong> · Target SDK: <strong>Android 15 (API 35)</strong> · License: Proprietary Free Distribution
        </p>
        <div className="cta-row" style={{ marginBottom: 18 }}>
          <a className="btn btn-primary" href="/downloads/HabitzTrackz-v1.0.0.apk" download>
            Download HabitzTrackz-v1.0.0.apk
          </a>
        </div>
        <h3>Verify APK Integrity (Optional)</h3>
        <div className="code-block">
          sha256sum HabitzTrackz-v1.0.0.apk
        </div>
        <p>
          <strong>Install instructions:</strong> Open the downloaded APK on your Android device, allow installation from your browser if prompted, and review the Android permission prompt. All future in-app updates require your explicit approval and verify the signing certificate automatically.
        </p>
      </div>
    </section>
  )
}

function ReleaseNotesPage() {
  return (
    <section className="page-section">
      <div className="pill">Changelog</div>
      <h1>Release Notes</h1>
      <div className="card" style={{ marginBottom: 18 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <h3>v1.0.0 — Initial Production Release</h3>
          <span className="badge badge-done">Current Release</span>
        </div>
        <ul style={{ marginLeft: 20, marginTop: 10, color: '#94a8a2', display: 'grid', gap: 6 }}>
          <li>Offline-first Room SQLite local storage with single local profile and zero accounts.</li>
          <li>All 5 habit types: Yes/No, Measurable Numerical, Duration (with live timer), Quit/Avoid, and Limit.</li>
          <li>Versioned schedules (Daily, Weekdays, Weekly Target, Interval, Specific Dates) preserving historical records.</li>
          <li>Minimal, Detailed, and Customizable Template dashboards + Dark &amp; Light Material 3 themes.</li>
          <li>Weekly, Monthly, and Yearly Heatmaps, Overall &amp; Individual Analytics, and CSV export.</li>
          <li>Built-in Achievements across 6 categories and Personal Challenges with predefined templates.</li>
          <li>Daily Journal with mood, tags, habit notes, and compressed local photo storage.</li>
          <li>Optional honour-based Social Challenges sharing only anonymous ID, display name, and progress %.</li>
          <li>Biometric lock, lock-screen notification privacy, Glance widgets, AES-256-GCM backups, and verified APK updates.</li>
        </ul>
      </div>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <h3>v1.1.0 — Planned Roadmap</h3>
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

function ContactPage() {
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [message, setMessage] = useState('')
  const [sent, setSent] = useState(false)

  const handleSubmit = (e) => {
    e.preventDefault()
    const subject = encodeURIComponent(`HabitzTrackz Support from ${name || 'User'}`)
    const body = encodeURIComponent(`${message}\n\nReply-To: ${email}`)
    window.location.href = `mailto:support@habitztrackz.app?subject=${subject}&body=${body}`
    setSent(true)
  }

  return (
    <section className="page-section">
      <div className="pill">Contact &amp; Support</div>
      <h1>Get in touch</h1>
      <p className="lead">Questions, bug reports, or feedback about HabitzTrackz? Reach us directly—this site uses zero tracking scripts.</p>
      <div className="card" style={{ maxWidth: 580 }}>
        <form onSubmit={handleSubmit}>
          <div className="form-field">
            <label htmlFor="c-name">Name</label>
            <input id="c-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="Your name" required />
          </div>
          <div className="form-field">
            <label htmlFor="c-email">Email</label>
            <input id="c-email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" required />
          </div>
          <div className="form-field">
            <label htmlFor="c-msg">Message</label>
            <textarea id="c-msg" rows={4} value={message} onChange={(e) => setMessage(e.target.value)} placeholder="Tell us your Android version and how we can help..." required />
          </div>
          <button className="btn btn-primary" type="submit">Open Email Client</button>
          {sent && <p style={{ marginTop: 10, color: '#2dd4bf' }}>Draft opened for support@habitztrackz.app.</p>}
        </form>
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
        <p><strong>Effective Date:</strong> V1.0 Release</p>
        <p><strong>1. Offline-First Personal Storage:</strong> HabitzTrackz stores all personal habit names, schedules, check-in records, streaks, analytics, journal entries, moods, tags, and photos strictly on your Android device inside a local Room SQLite database and app-private storage. We do not collect, transmit, or sell personal habit data.</p>
        <p><strong>2. No Mandatory Accounts or Telemetry:</strong> HabitzTrackz requires no user account, email address, Google sign-in, advertising identifier, or usage analytics tracker.</p>
        <p><strong>3. Optional Social Challenges:</strong> If you explicitly create or join an online Social Challenge, the app transmits only an anonymous randomly generated participant ID, your chosen display name, and numeric progress percentages (0–100%) for your linked habit. Personal habit titles, private history, notes, journals, and photos are never sent.</p>
        <p><strong>4. Optional APK Update Checks:</strong> When update checks are enabled, the app requests only the public release version manifest to compare against the installed version code.</p>
        <p><strong>5. Backups &amp; User Control:</strong> Local automatic backups reside in app-private storage and are removed by Android if you uninstall the app or clear data. Encrypted and unencrypted manual exports are written strictly where you choose.</p>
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
        <p><strong>1. APK Distribution:</strong> HabitzTrackz is distributed as a signed Android APK from the official HabitzTrackz website. Updates are never installed silently and always require explicit user confirmation.</p>
        <p><strong>2. Local Data Responsibility:</strong> Because HabitzTrackz does not operate cloud synchronization for personal habits, you are responsible for keeping external backups prior to uninstalling the app, clearing app data, or switching devices.</p>
        <p><strong>3. Honour-Based Social Challenges:</strong> Online challenges rely on self-reported habit progress percentages. HabitzTrackz does not claim or guarantee anti-cheat verification for self-reported progress.</p>
        <p><strong>4. Notifications &amp; Alarms:</strong> Reminder delivery relies on Android system permissions and device power management. Exact alarm delivery cannot be guaranteed across all OEM battery optimization modes.</p>
      </div>
    </section>
  )
}
