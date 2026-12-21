package com.habitztrackz.app.core.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.pm.PackageInfoCompat
import com.habitztrackz.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

sealed class UpdateCheckResult {
    data object NotConfigured : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data class Available(val release: ReleaseInfo, val mandatory: Boolean, val shouldPrompt: Boolean) : UpdateCheckResult()
    data class Incompatible(val release: ReleaseInfo, val reason: String) : UpdateCheckResult()
    data class Failed(val message: String) : UpdateCheckResult()
}

sealed class DownloadState {
    data object Idle : DownloadState()
    data class Downloading(val versionCode: Int, val downloadedBytes: Long, val totalBytes: Long) : DownloadState() {
        val progress: Float get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    }
    data class Verifying(val versionCode: Int) : DownloadState()
    data class Verified(val release: ReleaseInfo, val apkFile: File) : DownloadState()
    data class Failed(val versionCode: Int, val reason: String, val canResume: Boolean) : DownloadState()
}

sealed class InstallState {
    data object Idle : InstallState()
    data object NeedsInstallPermission : InstallState()
    data object WaitingForUser : InstallState()
    data class Cancelled(val message: String) : InstallState()
    data class Failed(val message: String) : InstallState()
    /** Shown on the first launch of the new version, after Android has actually installed it. */
    data class Completed(val versionName: String) : InstallState()
}

/**
 * Secure, user-approved self-update for an APK distributed outside the Play Store.
 *
 * Trust chain:
 *  1. Manifest fetched over HTTPS from the build-time configured URL (no HTTPS→HTTP redirects).
 *  2. Manifest must name this application ID and the trusted signing certificate baked into the build.
 *  3. APK URL must start with the build-time allowed prefix (this repository's GitHub Releases).
 *  4. Downloaded file must match the manifest size and SHA-256 (integrity).
 *  5. Android must parse the APK as this package ID with the expected, higher version code (compatibility).
 *  6. The APK's signing certificate must equal the trusted certificate AND the installed app's
 *     certificate (authenticity — a checksum alone proves nothing about the publisher).
 *  7. Installation goes through PackageInstaller with USER_ACTION_REQUIRED: never silent.
 */
@Singleton
class ApkUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
    private val json: Json,
    private val stateStore: UpdateStateStore
) {
    private val http: OkHttpClient = okHttpClient.newBuilder()
        .followSslRedirects(false) // never follow an https → http downgrade
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState: StateFlow<DownloadState> = _download.asStateFlow()

    private val _install = MutableStateFlow<InstallState>(InstallState.Idle)
    val installState: StateFlow<InstallState> = _install.asStateFlow()

    private val _lastResult = MutableStateFlow<UpdateCheckResult?>(null)
    /** Most recent check result in this process (shared by the dashboard banner, dialog and About screen). */
    val lastResult: StateFlow<UpdateCheckResult?> = _lastResult.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    /** Ensures the optional-update dialog appears at most once per app session. */
    @Volatile var promptShownThisSession: Boolean = false

    private val updatesDir: File get() = File(context.cacheDir, "apk_updates").apply { mkdirs() }

    fun trustConfig(): UpdateTrustConfig = UpdateTrustConfig(
        manifestUrl = BuildConfig.UPDATE_MANIFEST_URL,
        applicationId = context.packageName,
        installedVersionCode = BuildConfig.VERSION_CODE,
        trustedCertSha256 = UpdatePolicy.normalizeHex(BuildConfig.RELEASE_CERT_SHA256),
        allowedApkUrlPrefix = BuildConfig.UPDATE_APK_URL_PREFIX,
        deviceSdkInt = Build.VERSION.SDK_INT
    )

    // ------------------------------------------------------------------ checking

    suspend fun checkForUpdate(): UpdateCheckResult {
        _isChecking.value = true
        return try {
            performCheck().also { _lastResult.value = it }
        } finally {
            _isChecking.value = false
        }
    }

    private suspend fun performCheck(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val trust = trustConfig()
        if (!trust.isConfigured) return@withContext UpdateCheckResult.NotConfigured

        val fetched = runCatching { fetchManifest(trust.manifestUrl) }
        val (manifest, raw) = fetched.getOrElse { ex ->
            val msg = when (ex) {
                is IOException -> "Couldn't reach the update server. Check your connection and try again."
                else -> "The update information could not be read."
            }
            stateStore.recordCheck("Failed: $msg", null)
            return@withContext UpdateCheckResult.Failed(msg)
        }

        // "Later" hides an optional update for one day; after that it is offered again when the app opens.
        val stored = stateStore.snapshot()
        val laterStillActive = System.currentTimeMillis() - stored.dismissedAtEpochMs < LATER_SNOOZE_MS
        val dismissed = if (laterStillActive) stored.dismissedVersionCode else 0
        val result = when (val d = UpdatePolicy.evaluate(manifest, trust, dismissed)) {
            UpdateDecision.UpToDate -> UpdateCheckResult.UpToDate
            is UpdateDecision.Available -> UpdateCheckResult.Available(d.release, d.mandatory, d.shouldPrompt)
            is UpdateDecision.Incompatible -> UpdateCheckResult.Incompatible(d.release, d.reason)
            is UpdateDecision.Invalid -> UpdateCheckResult.Failed(d.reason)
        }
        val outcome = when (result) {
            UpdateCheckResult.UpToDate -> "Up to date"
            is UpdateCheckResult.Available -> "Version ${result.release.versionName} available"
            is UpdateCheckResult.Incompatible -> "Version ${result.release.versionName} not compatible"
            is UpdateCheckResult.Failed -> "Failed: ${result.message}"
            UpdateCheckResult.NotConfigured -> "Not configured"
        }
        // Only cache manifests that passed validation, so release history never shows untrusted data.
        stateStore.recordCheck(outcome, raw.takeIf { result !is UpdateCheckResult.Failed })
        result
    }

    fun parseCachedManifest(raw: String?): UpdateManifest? =
        raw?.let { runCatching { json.decodeFromString(UpdateManifest.serializer(), it) }.getOrNull() }

    private fun fetchManifest(url: String): Pair<UpdateManifest, String> {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            if (!response.request.url.isHttps) throw IOException("Insecure redirect")
            val body = response.body ?: throw IOException("Empty response")
            val bytes = body.byteStream().use { input -> input.readNBytesCompat(MAX_MANIFEST_BYTES + 1) }
            if (bytes.size > MAX_MANIFEST_BYTES) throw IllegalStateException("Manifest too large")
            val raw = String(bytes, Charsets.UTF_8)
            return json.decodeFromString(UpdateManifest.serializer(), raw) to raw
        }
    }

    suspend fun dismiss(release: ReleaseInfo) = stateStore.dismiss(release.versionCode)

    // ------------------------------------------------------------------ download + verify

    suspend fun downloadAndVerify(release: ReleaseInfo): DownloadState = withContext(Dispatchers.IO) {
        val trust = trustConfig()
        UpdatePolicy.validateRelease(release, trust)?.let {
            return@withContext fail(release, "Update rejected: $it.", canResume = false)
        }
        if (release.versionCode <= trust.installedVersionCode) {
            return@withContext fail(release, "This version is already installed.", canResume = false)
        }

        // Remove stale downloads of other versions.
        updatesDir.listFiles()?.filter { !it.name.startsWith("${release.versionCode}.") }?.forEach { it.delete() }
        val partFile = File(updatesDir, "${release.versionCode}.apk.part")
        val apkFile = File(updatesDir, "${release.versionCode}.apk")
        apkFile.delete()

        try {
            downloadWithResume(release, partFile)
        } catch (e: IOException) {
            return@withContext fail(release, "Download interrupted. Tap Update to resume.", canResume = true)
        } catch (e: SecurityException) {
            partFile.delete()
            return@withContext fail(release, e.message ?: "Download rejected.", canResume = false)
        }

        _download.value = DownloadState.Verifying(release.versionCode)
        val problem = verifyApk(partFile, release, trust)
        if (problem != null) {
            partFile.delete()
            return@withContext fail(release, problem, canResume = false)
        }
        if (!partFile.renameTo(apkFile)) {
            partFile.delete()
            return@withContext fail(release, "Could not prepare the verified update file.", canResume = false)
        }
        DownloadState.Verified(release, apkFile).also { _download.value = it }
    }

    private suspend fun downloadWithResume(release: ReleaseInfo, partFile: File) {
        val expected = release.apkSizeBytes
        if (partFile.length() > expected) partFile.delete()
        var existing = partFile.length()
        if (existing == expected) return

        val builder = Request.Builder().url(release.apkUrl)
        if (existing > 0) builder.header("Range", "bytes=$existing-")
        http.newCall(builder.build()).execute().use { response ->
            if (!response.request.url.isHttps) throw SecurityException("Download was redirected to an insecure location.")
            val append = when (response.code) {
                206 -> true
                200 -> { existing = 0; false }
                416 -> { partFile.delete(); throw IOException("Range not satisfiable") }
                else -> throw IOException("HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty response")
            body.byteStream().use { input ->
                FileOutputStream(partFile, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = existing
                    _download.value = DownloadState.Downloading(release.versionCode, downloaded, expected)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        downloaded += read
                        if (downloaded > expected) throw SecurityException("Downloaded file is larger than the published APK size.")
                        output.write(buffer, 0, read)
                        _download.value = DownloadState.Downloading(release.versionCode, downloaded, expected)
                    }
                }
            }
        }
        if (partFile.length() != expected) throw IOException("Incomplete download")
    }

    /** Returns null when every check passes, otherwise a user-facing reason. */
    private fun verifyApk(file: File, release: ReleaseInfo, trust: UpdateTrustConfig): String? {
        if (file.length() != release.apkSizeBytes) return "Downloaded file size does not match the release."

        val actualSha = sha256Hex(file)
        if (!MessageDigest.isEqual(actualSha.toByteArray(), UpdatePolicy.normalizeHex(release.sha256).toByteArray())) {
            return "Integrity check failed: the file is corrupted or was modified."
        }

        val info = archivePackageInfo(file) ?: return "Android could not read the downloaded APK."
        if (info.packageName != trust.applicationId) return "The download is not HabitzTrackz (unexpected package)."
        val archiveVersion = PackageInfoCompat.getLongVersionCode(info)
        if (archiveVersion != release.versionCode.toLong()) return "The APK version does not match the release information."
        if (archiveVersion <= trust.installedVersionCode) return "The APK is not newer than the installed version."
        val minSdk = info.applicationInfo?.minSdkVersion ?: 0
        if (minSdk > Build.VERSION.SDK_INT) return "This update is not compatible with your Android version."

        val apkCerts = signerDigests(info)
        if (apkCerts.isEmpty()) return "The APK is not signed."
        if (apkCerts != setOf(trust.trustedCertSha256)) {
            return "Signature check failed: the APK is not signed with the official HabitzTrackz key."
        }
        val installedCerts = installedSignerDigests()
        if (installedCerts.isNotEmpty() && installedCerts != apkCerts) {
            return "Signature check failed: the update's signing key differs from the installed app."
        }
        return null
    }

    // ------------------------------------------------------------------ install

    fun canRequestPackageInstalls(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Hands the verified APK to Android's PackageInstaller. Android shows its own confirmation
     * screen; nothing is installed without the user's approval.
     */
    suspend fun install(verified: DownloadState.Verified) = withContext(Dispatchers.IO) {
        if (!canRequestPackageInstalls()) {
            _install.value = InstallState.NeedsInstallPermission
            return@withContext
        }
        // Re-verify immediately before install in case the cached file changed.
        verifyApk(verified.apkFile, verified.release, trustConfig())?.let {
            verified.apkFile.delete()
            _download.value = DownloadState.Failed(verified.release.versionCode, it, canResume = false)
            return@withContext
        }
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(verified.apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, verified.apkFile.length()).use { out ->
                    FileInputStream(verified.apkFile).use { it.copyTo(out, 64 * 1024) }
                    session.fsync(out)
                }
                val callback = Intent(context, UpdateInstallReceiver::class.java)
                    .setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS)
                    .setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(context, sessionId, callback, flags)
                stateStore.setPendingInstall(verified.release.versionCode)
                _install.value = InstallState.WaitingForUser
                session.commit(pending.intentSender)
            }
        }.onFailure {
            stateStore.setPendingInstall(0)
            _install.value = InstallState.Failed("Android could not start the installer. Please try again.")
        }
    }

    /** Called from [UpdateInstallReceiver] with the PackageInstaller status. */
    internal suspend fun onInstallStatus(status: Int, message: String?) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> _install.value = InstallState.WaitingForUser
            PackageInstaller.STATUS_SUCCESS -> Unit // the process is replaced; success is confirmed on next launch
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                stateStore.setPendingInstall(0)
                _install.value = InstallState.Cancelled("Update cancelled. You can install it any time from Settings › About.")
            }
            else -> {
                stateStore.setPendingInstall(0)
                val reason = when (status) {
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough storage space to install the update."
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "The update is not compatible with this device."
                    PackageInstaller.STATUS_FAILURE_CONFLICT -> "The update conflicts with the installed app."
                    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Installation was blocked by the device."
                    else -> "Installation failed${message?.let { ": $it" } ?: "."}"
                }
                _install.value = InstallState.Failed(reason)
            }
        }
    }

    /**
     * Runs on every app start: confirms whether a previously started update really installed,
     * and clears downloaded APKs once they are no longer needed.
     */
    suspend fun reconcileAfterLaunch() = withContext(Dispatchers.IO) {
        val pending = stateStore.snapshot().pendingInstallVersionCode
        if (pending > 0 && BuildConfig.VERSION_CODE >= pending) {
            stateStore.setPendingInstall(0)
            _install.value = InstallState.Completed(BuildConfig.VERSION_NAME)
        }
        updatesDir.listFiles()?.forEach { f ->
            val code = f.name.substringBefore('.').toIntOrNull() ?: 0
            if (code <= BuildConfig.VERSION_CODE) f.delete()
        }
    }

    fun clearInstallMessage() {
        _install.value = InstallState.Idle
    }

    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    // ------------------------------------------------------------------ helpers

    private fun fail(release: ReleaseInfo, reason: String, canResume: Boolean): DownloadState =
        DownloadState.Failed(release.versionCode, reason, canResume).also { _download.value = it }

    @Suppress("DEPRECATION")
    private fun archivePackageInfo(file: File): PackageInfo? {
        val pm = context.packageManager
        val path = file.absolutePath
        val withSigning = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        if (withSigning?.signingInfo != null) return withSigning
        // Some Android versions omit signingInfo for archives; GET_SIGNATURES still reports the signer.
        return pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES) ?: withSigning
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signing = info.signingInfo
        // apkContentsSigners = the certificate(s) that actually signed this APK's contents.
        val sigs = (if (signing != null) signing.apkContentsSigners else info.signatures) ?: return emptySet()
        return sigs.map { sha256Hex(it.toByteArray()) }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun installedSignerDigests(): Set<String> = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        signerDigests(info)
    }.getOrDefault(emptySet())

    companion object {
        /** How long "Later" hides an optional update. */
        const val LATER_SNOOZE_MS = 24 * 60 * 60 * 1000L
        private const val MAX_MANIFEST_BYTES = 256 * 1024

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (total < limit) {
                val n = read(buf, 0, minOf(buf.size, limit - total))
                if (n == -1) break
                out.write(buf, 0, n)
                total += n
            }
            return out.toByteArray()
        }
    }
}
