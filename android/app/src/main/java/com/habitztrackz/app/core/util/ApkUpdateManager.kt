package com.habitztrackz.app.core.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.habitztrackz.app.BuildConfig
import com.habitztrackz.app.data.remote.AppUpdateApi
import com.habitztrackz.app.data.remote.AppUpdateReleaseDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()
    data class UpdateAvailable(val release: AppUpdateReleaseDto) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

sealed class ApkVerificationResult {
    data class Verified(val apkFile: File) : ApkVerificationResult()
    data class Failed(val reason: String) : ApkVerificationResult()
}

@Singleton
class ApkUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updateApi: AppUpdateApi,
    private val okHttpClient: OkHttpClient
) {
    suspend fun checkForUpdate(
        manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val release = updateApi.fetchLatestRelease(manifestUrl)
            if (release.versionCode > BuildConfig.VERSION_CODE) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate
            }
        }.getOrElse { ex ->
            UpdateCheckResult.Error(ex.message ?: "Unable to reach update server.")
        }
    }

    suspend fun downloadAndVerifyApk(
        release: AppUpdateReleaseDto,
        onProgress: (Float) -> Unit = {}
    ): ApkVerificationResult = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "apk_updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "HabitzTrackz-${release.versionName}.apk")

            val request = Request.Builder().url(release.apkUrl).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext ApkVerificationResult.Failed("Download failed (HTTP ${response.code}).")
                }
                val body = response.body ?: return@withContext ApkVerificationResult.Failed("Empty APK response.")
                val total = body.contentLength().coerceAtLeast(release.apkSizeBytes)
                body.byteStream().use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }

            // 1. Verify SHA-256 file checksum
            val computedSha256 = sha256OfFile(apkFile)
            if (release.sha256.isNotBlank() && !computedSha256.equals(release.sha256, ignoreCase = true)) {
                apkFile.delete()
                return@withContext ApkVerificationResult.Failed(
                    "APK checksum verification failed. File may be tampered or corrupted."
                )
            }

            // 2. Verify APK signing certificate matches currently installed app
            val installedSigs = getInstalledSigningCertDigests()
            val downloadedSigs = getArchiveSigningCertDigests(apkFile)
            if (downloadedSigs.isEmpty()) {
                apkFile.delete()
                return@withContext ApkVerificationResult.Failed("Could not read signing certificate from downloaded APK.")
            }
            val matchesInstalled = installedSigs.any { it in downloadedSigs }
            val matchesExpected = release.signingCertSha256.isBlank() ||
                downloadedSigs.any { it.equals(release.signingCertSha256, ignoreCase = true) }

            if (!matchesInstalled || !matchesExpected) {
                apkFile.delete()
                return@withContext ApkVerificationResult.Failed(
                    "APK signing certificate does not match HabitzTrackz's trusted signature."
                )
            }

            ApkVerificationResult.Verified(apkFile)
        }.getOrElse { ex ->
            ApkVerificationResult.Failed(ex.message ?: "APK download or verification error.")
        }
    }

    /**
     * Launches Android's system PackageInstaller for explicit user-approved installation.
     */
    fun buildInstallIntent(apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledSigningCertDigests(): Set<String> {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        val signers = info.signingInfo?.apkContentsSigners ?: return emptySet()
        return signers.map { sha256Bytes(it.toByteArray()) }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun getArchiveSigningCertDigests(apkFile: File): Set<String> {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } ?: return emptySet()
        val signers = info.signingInfo?.apkContentsSigners ?: return emptySet()
        return signers.map { sha256Bytes(it.toByteArray()) }.toSet()
    }

    private fun sha256Bytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
