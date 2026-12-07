package com.habitztrackz.app

import com.habitztrackz.app.core.update.ReleaseInfo
import com.habitztrackz.app.core.update.ReleaseNotes
import com.habitztrackz.app.core.update.UpdateDecision
import com.habitztrackz.app.core.update.UpdateManifest
import com.habitztrackz.app.core.update.UpdatePolicy
import com.habitztrackz.app.core.update.UpdateTrustConfig
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    private val cert = "a".repeat(64)
    private val prefix = "https://github.com/owner/habitztrackz/releases/download/"
    private val trust = UpdateTrustConfig(
        manifestUrl = "https://github.com/owner/habitztrackz/releases/latest/download/update-manifest.json",
        applicationId = "com.habitztrackz.app",
        installedVersionCode = 1_000_000,
        trustedCertSha256 = cert,
        allowedApkUrlPrefix = prefix,
        deviceSdkInt = 28
    )

    private fun release(code: Int, name: String = "1.0.1", url: String = "${prefix}v$name/HabitzTrackz-v$name.apk",
                        sha: String = "b".repeat(64), signer: String = cert, minSdk: Int = 28, mandatory: Boolean = false) =
        ReleaseInfo(name, code, "2026-12-08", url, 9_000_000, sha, signer, minSdk, mandatory, ReleaseNotes("Fixes", listOf("New"), listOf("Bug"), listOf("Sec")))

    private fun manifest(latest: ReleaseInfo, minSupported: Int = 0, appId: String = "com.habitztrackz.app", schema: Int = 1) =
        UpdateManifest(schema, appId, latest, minSupported, listOf(latest))

    @Test fun upToDateWhenSameOrOlderVersion() {
        assertEquals(UpdateDecision.UpToDate, UpdatePolicy.evaluate(manifest(release(1_000_000, "1.0.0")), trust, 0))
        assertEquals(UpdateDecision.UpToDate, UpdatePolicy.evaluate(manifest(release(999_999, "0.9.9")), trust, 0))
    }

    @Test fun optionalUpdatePromptsOnceThenRespectsLater() {
        val d = UpdatePolicy.evaluate(manifest(release(1_000_001)), trust, dismissedVersionCode = 0) as UpdateDecision.Available
        assertFalse(d.mandatory)
        assertTrue(d.shouldPrompt)
        val later = UpdatePolicy.evaluate(manifest(release(1_000_001)), trust, dismissedVersionCode = 1_000_001) as UpdateDecision.Available
        assertFalse(later.shouldPrompt)
        val newer = UpdatePolicy.evaluate(manifest(release(1_000_002, "1.0.2")), trust, dismissedVersionCode = 1_000_001) as UpdateDecision.Available
        assertTrue(newer.shouldPrompt)
    }

    @Test fun mandatoryWhenBelowMinimumSupportedOrFlagged() {
        val belowMin = UpdatePolicy.evaluate(manifest(release(1_000_001), minSupported = 1_000_001), trust, 1_000_001) as UpdateDecision.Available
        assertTrue(belowMin.mandatory)
        assertTrue(belowMin.shouldPrompt) // "Later" never silences a mandatory update
        val flagged = UpdatePolicy.evaluate(manifest(release(1_000_001, mandatory = true)), trust, 0) as UpdateDecision.Available
        assertTrue(flagged.mandatory)
    }

    @Test fun rejectsUntrustedOrMalformedReleases() {
        val bad = listOf(
            release(1_000_001, url = "http://github.com/owner/habitztrackz/releases/download/v1.0.1/a.apk"),
            release(1_000_001, url = "https://evil.example.com/HabitzTrackz.apk"),
            release(1_000_001, url = "https://github.com/attacker/habitztrackz/releases/download/v1/a.apk"),
            release(1_000_001, url = "${prefix}../../../attacker/x.apk"),
            release(1_000_001, sha = ""),
            release(1_000_001, sha = "zz"),
            release(1_000_001, signer = "c".repeat(64)),
            release(0)
        )
        bad.forEach { assertTrue(it.toString(), UpdatePolicy.evaluate(manifest(it), trust, 0) is UpdateDecision.Invalid) }
    }

    @Test fun rejectsManifestForOtherAppOrSchema() {
        assertTrue(UpdatePolicy.evaluate(manifest(release(1_000_001), appId = "com.evil.app"), trust, 0) is UpdateDecision.Invalid)
        assertTrue(UpdatePolicy.evaluate(manifest(release(1_000_001), schema = 99), trust, 0) is UpdateDecision.Invalid)
    }

    @Test fun incompatibleWhenDeviceTooOld() {
        assertTrue(UpdatePolicy.evaluate(manifest(release(1_000_001, minSdk = 30)), trust, 0) is UpdateDecision.Incompatible)
    }

    @Test fun certificateFingerprintIsCaseAndColonInsensitive() {
        val colon = cert.uppercase().chunked(2).joinToString(":")
        assertEquals(null, UpdatePolicy.validateRelease(release(1_000_001, signer = colon), trust))
    }

    @Test fun parsesManifestPublishedByReleaseWorkflow() {
        val raw = """
            {"schema_version":1,"application_id":"com.habitztrackz.app","min_supported_version_code":1000000,
             "latest":{"version_name":"1.0.1","version_code":1000001,"release_date":"2026-12-09",
               "apk_url":"${prefix}v1.0.1/HabitzTrackz-v1.0.1.apk","apk_size_bytes":123,
               "sha256":"${"d".repeat(64)}","signing_cert_sha256":"$cert","min_sdk":28,"mandatory":false,
               "notes":{"summary":"s","whats_new":["a"],"bug_fixes":[],"security":[]},"unknown_future_field":true},
             "releases":[]}
        """.trimIndent()
        val m = Json { ignoreUnknownKeys = true }.decodeFromString(UpdateManifest.serializer(), raw)
        assertEquals(1_000_001, m.latest.versionCode)
        assertTrue(UpdatePolicy.evaluate(m, trust, 0) is UpdateDecision.Available)
    }

    @Test fun historyIsSortedAndDeduplicated() {
        val a = release(1_000_000, "1.0.0"); val b = release(1_000_001, "1.0.1")
        val m = UpdateManifest(1, "com.habitztrackz.app", b, 0, listOf(a, b, a))
        assertEquals(listOf(1_000_001, 1_000_000), UpdatePolicy.history(m).map { it.versionCode })
    }
}
