package com.skyplus.billdesk.printing.escpos

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/** Raw ESC/POS over a printer's TCP socket (port 9100 by default). */
class Tcp9100EscPosTransport(
    private val host: String,
    private val port: Int = 9100,
    private val connectTimeoutMillis: Int = 5_000,
    private val chunkDelayMillis: Long = ChunkedEscPosWriter.DEFAULT_INTER_CHUNK_DELAY_MILLIS
) : EscPosTransport {
    init {
        require(host.isNotBlank())
        require(port in 1..65535)
        require(connectTimeoutMillis > 0)
    }

    override val displayName: String = "TCP $host:$port"

    override suspend fun send(bytes: ByteArray) {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMillis)
            socket.soTimeout = connectTimeoutMillis
            val output = socket.getOutputStream()
            ChunkedEscPosWriter.write(bytes, chunkDelayMillis) { data, offset, length ->
                output.write(data, offset, length)
                output.flush()
            }
        } finally {
            try { socket.close() } catch (_: IOException) { /* ignore close failure */ }
        }
    }
}
