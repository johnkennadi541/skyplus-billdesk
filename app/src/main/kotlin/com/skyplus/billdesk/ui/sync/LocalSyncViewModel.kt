package com.skyplus.billdesk.ui.sync

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.sync.local.LocalEventMerger
import com.skyplus.billdesk.sync.local.LocalSyncProtocol
import com.skyplus.billdesk.sync.local.LocalSyncStatus
import com.skyplus.billdesk.sync.local.LocalWifiEventSync
import com.skyplus.billdesk.sync.local.SyncMergeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/** Store the shared pairing secret in Android Keystore/secure provisioning in production. */
data class LocalSyncUiState(
    val status: LocalSyncStatus = LocalSyncStatus.Idle,
    val peerHost: String = "",
    val pairingSecret: String = "",
    val automaticSync: Boolean = false,
    val lastSyncMillis: Long? = null,
    val lastSequenceByDevice: Map<String, Long> = emptyMap(),
    val alerts: List<String> = emptyList(),
    val error: String? = null
)

class LocalSyncViewModel(application: Application) : AndroidViewModel(application) {
    private val database = KitchenPosDatabase.getInstance(application)
    private val dao = database.dao()
    private val deviceId = Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf(String::isNotBlank) ?: UUID.randomUUID().toString()
    private val mutable = MutableStateFlow(LocalSyncUiState())
    val state: StateFlow<LocalSyncUiState> = mutable.asStateFlow()
    private var syncService: LocalWifiEventSync? = null

    fun configure(peerHost: String, pairingSecret: String) {
        mutable.value = mutable.value.copy(peerHost = peerHost.trim(), pairingSecret = pairingSecret)
        if (pairingSecret.length >= 16) ensureListener()
    }

    fun manualSync() = syncNow()

    fun setAutomaticSync(enabled: Boolean) {
        mutable.value = mutable.value.copy(automaticSync = enabled)
        if (enabled) {
            ensureListener()
            viewModelScope.launch {
                while (isActive && mutable.value.automaticSync) {
                    syncNow()
                    delay(AUTO_SYNC_INTERVAL_MILLIS)
                }
            }
        }
    }

    private fun ensureListener() {
        val current = mutable.value
        if (current.pairingSecret.length < 16 || syncService != null) return
        val service = LocalWifiEventSync(getApplication(), database, dao, deviceId, current.pairingSecret)
        syncService = service
        viewModelScope.launch(Dispatchers.IO) {
            service.listen(onStatus = ::consumeStatus)
        }
    }

    private fun syncNow() {
        val current = mutable.value
        if (current.peerHost.isBlank()) {
            mutable.value = current.copy(error = "Enter the other device's local Wi-Fi/hotspot IP address")
            return
        }
        if (current.pairingSecret.length < 16) {
            mutable.value = current.copy(error = "Pairing secret must contain at least 16 characters")
            return
        }
        ensureListener()
        viewModelScope.launch {
            try {
                val service = syncService ?: error("Sync listener is starting")
                val result = service.syncWith(current.peerHost, onStatus = ::consumeStatus)
                consumeResult(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.value = mutable.value.copy(error = failure.message ?: "Local sync failed")
            }
        }
    }

    private fun consumeStatus(status: LocalSyncStatus) {
        mutable.value = mutable.value.copy(status = status,
            error = (status as? LocalSyncStatus.Failed)?.reason ?: mutable.value.error)
        if (status is LocalSyncStatus.Synced) consumeResult(status.result, status.atEpochMillis)
    }

    private fun consumeResult(result: SyncMergeResult, atMillis: Long = System.currentTimeMillis()) {
        val alerts = buildList {
            addAll(result.conflicts)
            if (result.cancellationsApplied > 0) add("${result.cancellationsApplied} cancellation event(s) applied at priority 100")
            if (result.missingSequencesFetched > 0) add("Fetched ${result.missingSequencesFetched} missing event sequence(s)")
        }
        mutable.value = mutable.value.copy(lastSyncMillis = atMillis,
            lastSequenceByDevice = result.lastSequenceByDevice, alerts = alerts, error = null)
    }

    override fun onCleared() {
        syncService?.stopListening()
        syncService = null
        super.onCleared()
    }

    companion object { private const val AUTO_SYNC_INTERVAL_MILLIS = 30_000L }
}
