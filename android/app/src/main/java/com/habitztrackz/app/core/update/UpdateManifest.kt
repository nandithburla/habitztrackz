package com.habitztrackz.app.core.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Update manifest published by the release workflow as a GitHub Release asset
 * (`update-manifest.json`). Schema documented in docs/APP_UPDATE_SYSTEM.md.
 */
@Serializable
data class UpdateManifest(
    @SerialName("schema_version") val schemaVersion: Int,
    @SerialName("application_id") val applicationId: String,
    val latest: ReleaseInfo,
    @SerialName("min_supported_version_code") val minSupportedVersionCode: Int = 0,
    val releases: List<ReleaseInfo> = emptyList()
)

@Serializable
data class ReleaseInfo(
    @SerialName("version_name") val versionName: String,
    @SerialName("version_code") val versionCode: Int,
    @SerialName("release_date") val releaseDate: String,
    @SerialName("apk_url") val apkUrl: String,
    @SerialName("apk_size_bytes") val apkSizeBytes: Long,
    val sha256: String,
    @SerialName("signing_cert_sha256") val signingCertSha256: String,
    @SerialName("min_sdk") val minSdk: Int = 28,
    val mandatory: Boolean = false,
    val notes: ReleaseNotes = ReleaseNotes()
)

@Serializable
data class ReleaseNotes(
    val summary: String = "",
    @SerialName("whats_new") val whatsNew: List<String> = emptyList(),
    @SerialName("bug_fixes") val bugFixes: List<String> = emptyList(),
    val security: List<String> = emptyList()
)

/** Build-time trust anchors baked into the APK (see app/build.gradle.kts). */
data class UpdateTrustConfig(
    val manifestUrl: String,
    val applicationId: String,
    val installedVersionCode: Int,
    val trustedCertSha256: String,
    val allowedApkUrlPrefix: String,
    val deviceSdkInt: Int
) {
    val isConfigured: Boolean
        get() = manifestUrl.startsWith("https://") &&
            allowedApkUrlPrefix.startsWith("https://") &&
            UpdatePolicy.isSha256Hex(trustedCertSha256)
}

sealed class UpdateDecision {
    data object UpToDate : UpdateDecision()
    data class Available(
        val release: ReleaseInfo,
        val mandatory: Boolean,
        val shouldPrompt: Boolean
    ) : UpdateDecision()
    data class Incompatible(val release: ReleaseInfo, val reason: String) : UpdateDecision()
    data class Invalid(val reason: String) : UpdateDecision()
}

/** Pure decision logic, independent of Android, so it can be unit-tested exhaustively. */
object UpdatePolicy {
    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")
    const val SUPPORTED_SCHEMA_VERSION = 1
    const val MAX_APK_BYTES = 250L * 1024 * 1024

    fun isSha256Hex(value: String): Boolean = SHA256_HEX.matches(value.lowercase())

    fun normalizeHex(value: String): String = value.replace(":", "").trim().lowercase()

    /** Returns null when the release entry is acceptable, otherwise the reason it is not. */
    fun validateRelease(release: ReleaseInfo, trust: UpdateTrustConfig): String? {
        if (release.versionCode <= 0) return "invalid version code"
        if (release.versionName.isBlank() || release.versionName.length > 32) return "invalid version name"
        if (!release.apkUrl.startsWith("https://")) return "APK URL is not HTTPS"
        if (!release.apkUrl.startsWith(trust.allowedApkUrlPrefix)) return "APK URL is not a trusted release location"
        if (release.apkUrl.contains("..") || release.apkUrl.contains('@')) return "APK URL is malformed"
        if (!isSha256Hex(normalizeHex(release.sha256))) return "missing or malformed SHA-256 checksum"
        if (release.apkSizeBytes <= 0 || release.apkSizeBytes > MAX_APK_BYTES) return "invalid APK size"
        if (normalizeHex(release.signingCertSha256) != normalizeHex(trust.trustedCertSha256)) {
            return "release is not signed with the trusted HabitzTrackz certificate"
        }
        return null
    }

    fun evaluate(
        manifest: UpdateManifest,
        trust: UpdateTrustConfig,
        dismissedVersionCode: Int
    ): UpdateDecision {
        if (manifest.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return UpdateDecision.Invalid("Unsupported update manifest version ${manifest.schemaVersion}.")
        }
        if (manifest.applicationId != trust.applicationId) {
            return UpdateDecision.Invalid("Update manifest is for a different app.")
        }
        val latest = manifest.latest
        validateRelease(latest, trust)?.let { return UpdateDecision.Invalid("Update rejected: $it.") }

        if (latest.versionCode <= trust.installedVersionCode) return UpdateDecision.UpToDate

        if (trust.deviceSdkInt < latest.minSdk) {
            return UpdateDecision.Incompatible(
                latest,
                "Version ${latest.versionName} requires Android API ${latest.minSdk}; this device runs API ${trust.deviceSdkInt}."
            )
        }
        val mandatory = latest.mandatory || trust.installedVersionCode < manifest.minSupportedVersionCode
        val shouldPrompt = mandatory || latest.versionCode > dismissedVersionCode
        return UpdateDecision.Available(latest, mandatory, shouldPrompt)
    }

    /** Release history for display: valid entries only, newest first, de-duplicated by version code. */
    fun history(manifest: UpdateManifest): List<ReleaseInfo> =
        (manifest.releases + manifest.latest)
            .filter { it.versionCode > 0 && it.versionName.isNotBlank() }
            .distinctBy { it.versionCode }
            .sortedByDescending { it.versionCode }
}
