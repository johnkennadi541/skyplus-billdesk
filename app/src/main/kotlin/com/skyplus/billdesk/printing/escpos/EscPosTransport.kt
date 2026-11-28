package com.skyplus.billdesk.printing.escpos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Minimal write-only transport contract shared by Bluetooth SPP, TCP and USB. */
interface EscPosTransport {
    val displayName: String
    suspend fun send(bytes: ByteArray)
}

/** Writes bounded chunks and pauses between writes for small printer buffers. */
object ChunkedEscPosWriter {
    const val CHUNK_SIZE_BYTES = 128
    const val DEFAULT_INTER_CHUNK_DELAY_MILLIS = 20L

    suspend fun write(
        bytes: ByteArray,
        delayMillis: Long = DEFAULT_INTER_CHUNK_DELAY_MILLIS,
        sink: suspend (ByteArray, offset: Int, length: Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        require(delayMillis >= 0)
        var offset = 0
        while (offset < bytes.size) {
            val length = minOf(CHUNK_SIZE_BYTES, bytes.size - offset)
            sink(bytes, offset, length)
            offset += length
            if (offset < bytes.size && delayMillis > 0) delay(delayMillis)
        }
    }
}
