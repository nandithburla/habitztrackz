# HabitzTrackz — Android Release Guide

## Signing key
| Item | Value |
|---|---|
| Keystore | `%USERPROFILE%\.habitztrackz-release\habitztrackz-release.jks` (PKCS12, RSA 4096, valid 10,000 days). **Not in the repo.** |
| Alias | `habitztrackz` |
| Certificate SHA-256 | `CC:12:83:DD:FF:18:5E:E7:0F:4F:98:31:FB:86:89:85:F2:C5:56:F2:8F:7D:14:DD:86:C2:AE:A2:03:35:4F:8E` |
| Passwords | `RELEASE_SIGNING_SECRETS.txt` in the same folder. Move them into a password manager, then delete the file. |

> 🔑 **If this key is lost, no existing install can ever be updated.** Keep at least two offline copies of the `.jks` file and its passwords, in separate places. Never commit the key, email it, or paste it into chat.

How to check that a key file is the right one:
```powershell
keytool -list -v -keystore "$env:USERPROFILE\.habitztrackz-release\habitztrackz-release.jks" -alias habitztrackz
```
Type the password when prompted, then compare the `SHA256:` line with the fingerprint above.

## Release checklist
1. Make sure `main` is green (Android CI, Backend, Website).
2. Bump `android/version.properties`, for example `VERSION_NAME=1.0.1`.
3. Add `android/release-notes/1.0.1.json`, copying the shape of `1.0.0.json`. Set `"mandatory": true` only for security or data-loss fixes.
4. If the Room schema changed:
   - increase the database version
   - add a `Migration` and commit the exported schema JSON
   - extend `HabitzMigrationTest`
5. Commit, open a PR, and merge it to `main`.
6. Tag and push:
   ```powershell
   git tag v1.0.1
   ```
   ```powershell
   git push origin v1.0.1
   ```
7. Watch the **Release (signed APK)** workflow. When it succeeds:
   - the GitHub Release has the APK, `.sha256` and `update-manifest.json`
   - the website Download page shows the new version
   - installed apps offer the update
8. Smoke test: on a phone running the previous version, use *Settings › About & updates › Check now* and confirm the update installs and keeps your data.

## Building a release locally (verification only, never distribute)
CI is the only official signer. To check a release build on your own machine:
```powershell
$env:HABITZ_KEYSTORE_FILE="$env:USERPROFILE\.habitztrackz-release\habitztrackz-release.jks"
```
```powershell
$env:HABITZ_KEY_ALIAS="habitztrackz"
```
```powershell
$env:HABITZ_KEYSTORE_PASSWORD=Read-Host "Keystore password"
```
```powershell
$env:HABITZ_KEY_PASSWORD=$env:HABITZ_KEYSTORE_PASSWORD
```
```powershell
.\gradlew.bat :app:assembleRelease "-Phabitz.githubRepo=OWNER/REPO" "-Phabitz.releaseCertSha256=cc1283ddff185ee70f4f9831fb868985f2c556f28f7d14dd86c2aea203354f8e"
```
Run Gradle from the `android` folder. Close the terminal afterwards so the passwords leave memory.

Without signing variables, `assembleRelease` produces no signed APK. Debug builds (`com.habitztrackz.app.debug`) install side by side with release builds and can never replace one.

## Build facts
- `minSdk 28`, `targetSdk 35`, R8 minify and resource shrinking enabled, not debuggable.
- Signed with APK Signature Scheme v3, which every supported device (API 28+) verifies. AGP leaves out v2 and v1 at this minSdk. Verified locally: one signer, v3 = true.
- ProGuard rules keep the kotlinx-serialization models (backup payload, update manifest, remote DTOs) and the Room entities. They strip `Log.v/d/i`.

## Hotfix and rollback
- Fix forward. The versionCode must increase, and Android refuses downgrades for the same signing key.
- To stop a bad release from spreading, open GitHub → Releases, mark the previous release as **Latest**, and edit the bad release to *pre-release*. The manifest URL then serves the previous release's manifest. Devices already on the bad version stay there until a higher version ships.
