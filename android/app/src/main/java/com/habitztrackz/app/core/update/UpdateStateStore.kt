package com.habitztrackz.app.core.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.updateStateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "habitztrackz_update_state"
)

data class UpdateState(
    val lastCheckedAtEpochMs: Long = 0L,
    val lastCheckOutcome: String = "",
    val dismissedVersionCode: Int = 0,
    /** When "Later" was tapped; the update is offered again a day after that. */
    val dismissedAtEpochMs: Long = 0L,
    val pendingInstallVersionCode: Int = 0,
    val cachedManifestJson: String? = null
)

/** Persists update-check bookkeeping. Contains no personal data. */
@Singleton
class UpdateStateStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val LAST_CHECKED = longPreferencesKey("last_checked_at")
        val LAST_OUTCOME = stringPreferencesKey("last_check_outcome")
        val DISMISSED = intPreferencesKey("dismissed_version_code")
        val DISMISSED_AT = longPreferencesKey("dismissed_at")
        val PENDING = intPreferencesKey("pending_install_version_code")
        val MANIFEST = stringPreferencesKey("cached_manifest_json")
    }

    val state: Flow<UpdateState> = context.updateStateDataStore.data.map {
        UpdateState(
            lastCheckedAtEpochMs = it[Keys.LAST_CHECKED] ?: 0L,
            lastCheckOutcome = it[Keys.LAST_OUTCOME] ?: "",
            dismissedVersionCode = it[Keys.DISMISSED] ?: 0,
            dismissedAtEpochMs = it[Keys.DISMISSED_AT] ?: 0L,
            pendingInstallVersionCode = it[Keys.PENDING] ?: 0,
            cachedManifestJson = it[Keys.MANIFEST]
        )
    }

    suspend fun snapshot(): UpdateState = state.first()

    suspend fun recordCheck(outcome: String, manifestJson: String?) {
        context.updateStateDataStore.edit {
            it[Keys.LAST_CHECKED] = System.currentTimeMillis()
            it[Keys.LAST_OUTCOME] = outcome.take(200)
            if (manifestJson != null) it[Keys.MANIFEST] = manifestJson
        }
    }

    suspend fun dismiss(versionCode: Int) {
        context.updateStateDataStore.edit {
            it[Keys.DISMISSED] = versionCode
            it[Keys.DISMISSED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setPendingInstall(versionCode: Int) {
        context.updateStateDataStore.edit {
            if (versionCode <= 0) it.remove(Keys.PENDING) else it[Keys.PENDING] = versionCode
        }
    }
}
