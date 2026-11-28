package com.skyplus.billdesk.sync.local

import com.skyplus.billdesk.data.local.entity.EventLogEntity
import com.skyplus.billdesk.data.local.entity.TableLeaseEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Authenticated, length-prefixed LAN frame. Pairing key must be shared out-of-band by operators. */
class LocalSyncProtocol(pairingSecret: String) {
    private val key = pairingSecret.toByteArray(StandardCharsets.UTF_8).also { require(it.size >= 16) { "Pairing secret must be at least 16 UTF-8 bytes" } }

    data class Snapshot(val events: List<EventLogEntity>, val leases: List<TableLeaseEntity>)

    fun write(output: DataOutputStream, snapshot: Snapshot) {
        val payload = encode(snapshot)
        require(payload.size <= MAX_FRAME_BYTES) { "Sync snapshot is too large; sync smaller event batches" }
        val signature = hmac(payload)
        output.writeInt(payload.size)
        output.write(payload)
        output.writeInt(signature.size)
        output.write(signature)
        output.flush()
    }

    fun read(input: DataInputStream): Snapshot {
        val size = try { input.readInt() } catch (e: EOFException) { throw e }
        require(size in 2..MAX_FRAME_BYTES) { "Invalid sync frame length" }
        val payload = ByteArray(size).also(input::readFully)
        val signatureSize = input.readInt()
        require(signatureSize == SIGNATURE_BYTES) { "Invalid sync signature length" }
        val received = ByteArray(signatureSize).also(input::readFully)
        require(constantTimeEquals(received, hmac(payload))) { "Peer authentication failed" }
        return decode(payload)
    }

    private fun encode(snapshot: Snapshot): ByteArray {
        val root = JSONObject().put("protocolVersion", PROTOCOL_VERSION)
        val eventArray = JSONArray()
        snapshot.events.forEach { event ->
            eventArray.put(JSONObject().put("deviceId", event.deviceId).put("sequence", event.sequence)
                .put("eventId", event.eventId).put("eventType", event.eventType)
                .put("aggregateType", event.aggregateType).put("aggregateId", event.aggregateId)
                .put("occurredAt", event.occurredAtEpochMillis).put("payload", event.payloadJson)
                .put("priority", event.priority).put("schemaVersion", event.schemaVersion))
        }
        val leaseArray = JSONArray()
        snapshot.leases.forEach { lease -> leaseArray.put(JSONObject()
            .put("tableNumber", lease.tableNumber).put("ownerDeviceId", lease.ownerDeviceId)
            .put("leaseToken", lease.leaseToken).put("expiresAt", lease.expiresAtEpochMillis)) }
        root.put("events", eventArray).put("leases", leaseArray)
        return root.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun decode(bytes: ByteArray): Snapshot {
        val root = JSONObject(String(bytes, StandardCharsets.UTF_8))
        require(root.optInt("protocolVersion") == PROTOCOL_VERSION) { "Unsupported sync protocol version" }
        val eventsJson = root.getJSONArray("events")
        val events = (0 until eventsJson.length()).map { i ->
            val row = eventsJson.getJSONObject(i)
            EventLogEntity(
                deviceId = row.getString("deviceId"), sequence = row.getLong("sequence"),
                eventId = row.getString("eventId"), eventType = row.getString("eventType"),
                aggregateType = row.getString("aggregateType"), aggregateId = row.getString("aggregateId"),
                occurredAtEpochMillis = row.getLong("occurredAt"), payloadJson = row.getString("payload"),
                priority = row.getInt("priority"), schemaVersion = row.getInt("schemaVersion")
            )
        }
        val leasesJson = root.getJSONArray("leases")
        val leases = (0 until leasesJson.length()).map { i ->
            val row = leasesJson.getJSONObject(i)
            TableLeaseEntity(row.getString("tableNumber"), row.getString("ownerDeviceId"),
                row.getString("leaseToken"), row.getLong("expiresAt"))
        }
        require(events.size <= MAX_EVENTS_PER_FRAME && leases.size <= MAX_LEASES_PER_FRAME) { "Sync frame item limit exceeded" }
        require(events.all { it.sequence > 0 && it.deviceId.isNotBlank() && it.eventId.isNotBlank() }) { "Invalid event identity" }
        return Snapshot(events, leases)
    }

    private fun hmac(payload: ByteArray): ByteArray = Mac.getInstance("HmacSHA256")
        .apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(payload)

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }

    companion object {
        const val PORT = 47832
        const val PROTOCOL_VERSION = 1
        const val MAX_FRAME_BYTES = 8 * 1024 * 1024
        const val MAX_EVENTS_PER_FRAME = 20_000
        const val MAX_LEASES_PER_FRAME = 256
        private const val SIGNATURE_BYTES = 32
    }
}
