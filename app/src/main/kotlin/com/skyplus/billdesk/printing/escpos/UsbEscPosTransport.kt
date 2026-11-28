package com.skyplus.billdesk.printing.escpos

import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbConstants
import java.io.IOException

/** USB bulk OUT endpoint transport. The caller must acquire permission and claim the interface first. */
class UsbEscPosTransport(
    private val connection: UsbDeviceConnection,
    private val endpoint: UsbEndpoint,
    private val timeoutMillis: Int = 5_000,
    private val chunkDelayMillis: Long = ChunkedEscPosWriter.DEFAULT_INTER_CHUNK_DELAY_MILLIS
) : EscPosTransport {
    init {
        require(endpoint.direction == UsbConstants.USB_DIR_OUT) { "ESC/POS endpoint must be USB OUT" }
        require(endpoint.type == UsbConstants.USB_ENDPOINT_XFER_BULK) { "ESC/POS requires a USB bulk endpoint" }
        require(timeoutMillis > 0)
    }

    override val displayName: String = "USB ESC/POS"

    override suspend fun send(bytes: ByteArray) {
        ChunkedEscPosWriter.write(bytes, chunkDelayMillis) { data, offset, length ->
            val written = connection.bulkTransfer(endpoint, data, offset, length, timeoutMillis)
            if (written != length) throw IOException("USB printer accepted $written of $length bytes")
        }
    }
}
