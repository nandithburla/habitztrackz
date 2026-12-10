<#
.SYNOPSIS
  Copies the HabitzTrackz release-signing secrets (and the optional database-backup secrets) from this
  computer into the GitHub repository's Actions secrets, without printing any value.

.DESCRIPTION
  Reads %USERPROFILE%\.habitztrackz-release\ (created when the release key was generated):
    habitztrackz-release.jks.base64   -> HABITZ_KEYSTORE_BASE64
    RELEASE_SIGNING_SECRETS.txt       -> HABITZ_KEYSTORE_PASSWORD, HABITZ_KEY_ALIAS, HABITZ_KEY_PASSWORD
  and, for the daily encrypted database backup (db-backup.yml):
    BACKUP_ENCRYPTION_PASSPHRASE      -> generated once and saved in that folder (keep it with the key backup)
    BACKUP_DATABASE_URL               -> DATABASE_URL_UNPOOLED from the repository's .env.local (written by
                                         `neon init`), otherwise pasted at a hidden prompt; Enter skips it

  Values go to GitHub CLI on standard input, never on the command line, and are never echoed.
  Needs GitHub CLI signed in to an account that can administer the repository:
    winget install --id GitHub.cli -e
    gh auth login

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\set-github-secrets.ps1
#>
[CmdletBinding()]
param(
    [string]$Repo = 'nandithburla/habitztrackz',
    [string]$KeyDir = (Join-Path $env:USERPROFILE '.habitztrackz-release')
)
$ErrorActionPreference = 'Stop'

function Set-RepoSecret([string]$Name, [string]$Value) {
    if ([string]::IsNullOrWhiteSpace($Value)) { throw "No value found for $Name." }
    $Value | gh secret set $Name --repo $Repo
    if ($LASTEXITCODE -ne 0) { throw "gh could not set $Name." }
    Write-Host "  set $Name"
}

if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    throw 'GitHub CLI is not installed. Run: winget install --id GitHub.cli -e   then: gh auth login'
}
gh auth status *> $null
if ($LASTEXITCODE -ne 0) { throw 'GitHub CLI is not signed in. Run: gh auth login' }
if (-not (Test-Path $KeyDir)) { throw "Key folder not found: $KeyDir" }

Write-Host "Release signing secrets -> $Repo"
$base64 = (Get-Content -Raw (Join-Path $KeyDir 'habitztrackz-release.jks.base64')) -replace '\s', ''
Set-RepoSecret 'HABITZ_KEYSTORE_BASE64' $base64

$values = @{}
foreach ($line in Get-Content (Join-Path $KeyDir 'RELEASE_SIGNING_SECRETS.txt')) {
    if ($line -match '^\s*(HABITZ_KEYSTORE_PASSWORD|HABITZ_KEY_ALIAS|HABITZ_KEY_PASSWORD)\s*=\s*(\S.*?)\s*$') {
        $values[$Matches[1]] = $Matches[2]
    }
}
foreach ($name in 'HABITZ_KEYSTORE_PASSWORD', 'HABITZ_KEY_ALIAS', 'HABITZ_KEY_PASSWORD') {
    Set-RepoSecret $name $values[$name]
}

Write-Host 'Database backup secrets (optional)'
$passFile = Join-Path $KeyDir 'BACKUP_ENCRYPTION_PASSPHRASE.txt'
if (-not (Test-Path $passFile)) {
    $bytes = New-Object byte[] 48
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    Set-Content -Path $passFile -Value ([Convert]::ToBase64String($bytes)) -NoNewline -Encoding ascii
    Write-Host "  generated a backup passphrase in $passFile (back it up with the signing key)"
}
Set-RepoSecret 'BACKUP_ENCRYPTION_PASSPHRASE' ((Get-Content -Raw $passFile).Trim())

# `neon init` writes the direct (unpooled) connection string to the repository's git-ignored .env.local.
$dbUrl = $null
$envLocal = Join-Path (Split-Path $PSScriptRoot -Parent) '.env.local'
if (Test-Path $envLocal) {
    foreach ($line in Get-Content $envLocal) {
        if ($line -match '^\s*DATABASE_URL_UNPOOLED\s*=\s*"?([^"]+)"?\s*$') { $dbUrl = $Matches[1] }
    }
    if ($dbUrl) { Write-Host '  using DATABASE_URL_UNPOOLED from .env.local (neon init)' }
}
if (-not $dbUrl) {
    $secure = Read-Host 'Paste the Neon connection string for backups (input hidden; press Enter to skip)' -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { $dbUrl = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
if ([string]::IsNullOrWhiteSpace($dbUrl)) {
    Write-Host '  skipped BACKUP_DATABASE_URL (the backup workflow stays inactive until it is set)'
} elseif ($dbUrl -notmatch '^postgres(ql)?://') {
    Write-Warning 'That does not look like a PostgreSQL connection string; BACKUP_DATABASE_URL was not set.'
} else {
    Set-RepoSecret 'BACKUP_DATABASE_URL' $dbUrl.Trim()
}
$dbUrl = $null

Write-Host 'Done. Secrets now in the repository:'
gh secret list --repo $Repo
