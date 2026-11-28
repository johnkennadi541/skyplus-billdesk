package com.skyplus.billdesk.sync.local

import android.content.Context
import android.net.wifi.WifiManager
import androidx.room.withTransaction
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.EventLogEntity
import com.skyplus.billdesk.sync.local.LocalSyncProtocol.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicBoolean

sealed interface LocalSyncStatus {
    data object Idle : LocalSyncStatus
    data class Listening(val port: Int) : LocalSyncStatus
    data class Syncing(val peer: String) : LocalSyncStatus
    data class Synced(val peer: String, val atEpochMillis: Long, val result: SyncMergeResult) : LocalSyncStatus
    data class Failed(val peer: String, val reason: String) : LocalSyncStatus
}

/** Manual IP pairing works with a phone hotspot or Wi-Fi Direct group; no Internet/router required. */
class LocalWifiEventSync(
    context: Context,
    private val database: KitchenPosDatabase,
    private val dao: KitchenPosDao,
    private val localDeviceId: String,
    pairingSecret: String,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private val appContext = context.applicationContext
    private val protocol = LocalSyncProtocol(pairingSecret)
    private val merger = LocalEventMerger(database, dao, localDeviceId, nowMillis)
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    @Volatile var status: LocalSyncStatus = LocalSyncStatus.Idle
        private set

    suspend fun listen(port: Int = LocalSyncProtocol.PORT, onStatus: (LocalSyncStatus) -> Unit = {}) = withContext(Dispatchers.IO) {
        require(port in 1024..65535)
        if (!running.compareAndSet(false, true)) return@withContext
        val wifiLock = (appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "BillDesk:LocalEventSync")
        try {
            wifiLock.acquire()
            ServerSocket(port).use { server ->
                serverSocket = server
                publish(LocalSyncStatus.Listening(port), onStatus)
                while (running.get()) {
                    try {
                        val socket = server.accept()
                        socket.use { peer ->
                            peer.soTimeout = SOCKET_TIMEOUT_MILLIS
                            val input = DataInputStream(BufferedInputStream(peer.getInputStream()))
                            val request = protocol.read(input)
                            val result = merger.exchange(request)
                            protocol.write(DataOutputStream(BufferedOutputStream(peer.getOutputStream())), snapshot())
                            publish(LocalSyncStatus.Synced(peer.inetAddress.hostAddress.orEmpty(), nowMillis(), result), onStatus)
                        }
                    } catch (closed: SocketException) {
                        if (running.get()) throw closed
                    }
                }
            }
        } finally {
            serverSocket = null
            running.set(false)
            if (wifiLock.isHeld) wifiLock.release()
            publish(LocalSyncStatus.Idle, onStatus)
        }
    }

    suspend fun syncWith(host: String, port: Int = LocalSyncProtocol.PORT, onStatus: (LocalSyncStatus) -> Unit = {}): SyncMergeResult = withContext(Dispatchers.IO) {
        require(host.isNotBlank() && port in 1024..65535)
        publish(LocalSyncStatus.Syncing(host), onStatus)
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS)
                socket.soTimeout = SOCKET_TIMEOUT_MILLIS
                val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                protocol.write(output, snapshot())
                val response = protocol.read(DataInputStream(BufferedInputStream(socket.getInputStream())))
                val result = merger.exchange(response)
                publish(LocalSyncStatus.Synced(host, nowMillis(), result), onStatus)
                result
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            publish(LocalSyncStatus.Failed(host, failure.message ?: failure.javaClass.simpleName), onStatus)
            throw failure
        }
    }

    fun stopListening() {
        running.set(false)
        try { serverSocket?.close() } catch (_: Exception) { }
    }

    private suspend fun snapshot(): Snapshot = Snapshot(
        events = dao.allEvents(LocalSyncProtocol.MAX_EVENTS_PER_FRAME),
        leases = dao.allTableLeases().filter { it.expiresAtEpochMillis > nowMillis() }
    )

    private fun publish(value: LocalSyncStatus, callback: (LocalSyncStatus) -> Unit) {
        status = value
        callback(value)
    }

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 5_000
        private const val SOCKET_TIMEOUT_MILLIS = 15_000
    }
}
