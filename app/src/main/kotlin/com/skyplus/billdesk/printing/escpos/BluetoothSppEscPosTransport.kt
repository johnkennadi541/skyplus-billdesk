package com.skyplus.billdesk.printing.escpos

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.util.UUID

/** Classic Bluetooth Serial Port Profile transport. Android 12+ callers need BLUETOOTH_CONNECT permission. */
class BluetoothSppEscPosTransport(
    private val device: BluetoothDevice,
    private val adapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter(),
    private val serviceUuid: UUID = SPP_UUID,
    private val chunkDelayMillis: Long = ChunkedEscPosWriter.DEFAULT_INTER_CHUNK_DELAY_MILLIS
) : EscPosTransport {
    override val displayName: String = "Bluetooth SPP (${device.address})"

    override suspend fun send(bytes: ByteArray) {
        val bluetoothAdapter = adapter ?: throw IOException("Bluetooth is not available on this device")
        var socket: BluetoothSocket? = null
        try {
            bluetoothAdapter.cancelDiscovery()
            socket = device.createRfcommSocketToServiceRecord(serviceUuid)
            socket.connect()
            val output = socket.outputStream
            ChunkedEscPosWriter.write(bytes, chunkDelayMillis) { data, offset, length ->
                output.write(data, offset, length)
                output.flush()
            }
        } finally {
            try { socket?.close() } catch (_: IOException) { /* preserve original result */ }
        }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
