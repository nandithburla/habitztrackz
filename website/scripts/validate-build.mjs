// Validates the production bundle before deployment. Fails the CI build on any problem.
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'

const dist = 'dist'
const errors = []
const fail = (msg) => errors.push(msg)

if (!existsSync(join(dist, 'index.html'))) fail('dist/index.html missing')
const html = existsSync(join(dist, 'index.html')) ? readFileSync(join(dist, 'index.html'), 'utf8') : ''
if (!/<title>[^<]*HabitzTrackz/.test(html)) fail('index.html has no HabitzTrackz <title>')

const walk = (d) => readdirSync(d).flatMap((f) => (statSync(join(d, f)).isDirectory() ? walk(join(d, f)) : [join(d, f)]))
const files = existsSync(dist) ? walk(dist) : []
const bundle = files.filter((f) => /\.(js|html|css)$/.test(f)).map((f) => readFileSync(f, 'utf8')).join('\n')

// Never ship a local/debug APK or a link to one.
if (files.some((f) => f.endsWith('.apk'))) fail('An APK file is inside the website bundle — APKs are served only from GitHub Releases')
if (/\/downloads\/[^"']*\.apk|app-debug\.apk/.test(bundle)) fail('Bundle links to a local or debug APK')
if (/localhost:|127\.0\.0\.1/.test(bundle)) fail('Bundle references localhost')
if (/sourceMappingURL/.test(bundle)) fail('Source maps must not be published')

// Release metadata must be valid JSON and, if present, point only at GitHub Releases.
const relPath = join(dist, 'releases.json')
if (!existsSync(relPath)) fail('dist/releases.json missing')
else {
  try {
    const rel = JSON.parse(readFileSync(relPath, 'utf8'))
    const prefix = /^https:\/\/github\.com\/[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+\/releases\/download\/v\d+\.\d+\.\d+\/HabitzTrackz-v\d+\.\d+\.\d+\.apk$/
    for (const r of [rel.latest, ...(rel.releases || [])].filter(Boolean)) {
      if (!prefix.test(r.apk_url || '')) fail(`Release ${r.version_name}: apk_url is not a GitHub Release asset`)
      if (!/^[0-9a-f]{64}$/.test(r.sha256 || '')) fail(`Release ${r.version_name}: invalid sha256`)
      if (!/^[0-9a-f]{64}$/.test(r.signing_cert_sha256 || '')) fail(`Release ${r.version_name}: invalid signing certificate`)
    }
    if (rel.latest && rel.repository && !rel.latest.apk_url.startsWith(`https://github.com/${rel.repository}/`)) {
      fail('latest.apk_url does not belong to the declared repository')
    }
  } catch (e) {
    fail(`releases.json is not valid JSON: ${e.message}`)
  }
}

// Security headers / single deployment pipeline.
const vercel = JSON.parse(readFileSync('vercel.json', 'utf8'))
// Vercel's Git integration may deploy production from `main` only; every other branch must be skipped.
if (vercel.git?.deploymentEnabled === false) fail('vercel.json must not disable Git deploys (Vercel deploys main)')
if (vercel.ignoreCommand !== '[ "$VERCEL_GIT_COMMIT_REF" != "main" ]') fail('vercel.json ignoreCommand must skip every branch except main')
// The short share link /apk must point at the latest published APK (or the download page before the first release).
{
  const rel = existsSync(relPath) ? JSON.parse(readFileSync(relPath, 'utf8')) : {}
  const apk = (vercel.redirects || []).find((r) => r.source === '/apk')
  const want = rel.latest?.apk_url || '/download'
  if (!apk) fail('vercel.json has no /apk redirect')
  else if (apk.destination !== want) fail(`vercel.json /apk redirects to ${apk.destination}, expected ${want}`)
  else if (apk.permanent !== false) fail('vercel.json /apk redirect must not be permanent (it changes with every release)')
}
const headerKeys = (vercel.headers || []).flatMap((h) => h.headers.map((x) => x.key.toLowerCase()))
for (const k of ['strict-transport-security', 'content-security-policy', 'x-content-type-options', 'x-frame-options']) {
  if (!headerKeys.includes(k)) fail(`vercel.json missing ${k} header`)
}

if (errors.length) {
  console.error('Website validation failed:\n - ' + errors.join('\n - '))
  process.exit(1)
}
console.log(`Website bundle OK (${files.length} files).`)
