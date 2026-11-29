package com.rm.interchange.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Listens for WebSocket upgrades alongside the TCP listener. Each binary message carries one Wire message. */
class WebSocketListener(port: Int, private val beat: Heartbeat, private val onConnection: (WireConnection) -> Unit) {
    private val server = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(port))
    }
    val port: Int get() = server.localPort

    // A slow HTTP request doesn't hold up the listener or start an unlimited number of threads.
    private val pending = HashSet<Socket>()
    private val handshakes = ThreadPoolExecutor(0, 8, 30, TimeUnit.SECONDS, SynchronousQueue()) { task ->
        Thread(task, "interchange-websocket-upgrade").apply { isDaemon = true }
    }
    private val thread = Thread(::accept, "interchange-websocket").apply { isDaemon = true }

    fun start() = thread.start()

    fun close() {
        try { server.close() } catch (_: IOException) {}
        synchronized(pending) { pending.forEach(::close) }
        handshakes.shutdown()
    }

    private fun accept() {
        while (!server.isClosed) {
            val socket = try { server.accept() } catch (_: IOException) { return }
            synchronized(pending) {
                if (server.isClosed) {
                    close(socket)
                    return
                }
                pending.add(socket)
            }
            try {
                handshakes.execute { upgrade(socket) }
            } catch (_: RejectedExecutionException) {
                synchronized(pending) { pending.remove(socket) }
                close(socket)
            }
        }
    }

    private fun upgrade(socket: Socket) {
        try {
            socket.soTimeout = 2_000
            val frames = WebSocketFrames(socket)
            frames.upgrade()
            synchronized(pending) { pending.remove(socket) }
            onConnection(Connection(socket, beat, frames))
        } catch (_: IOException) {
            close(socket)
        } finally {
            synchronized(pending) { pending.remove(socket) }
        }
    }

    private fun close(socket: Socket) {
        try { socket.close() } catch (_: IOException) {}
    }
}

private class WebSocketFrames(socket: Socket) : SocketFrames(socket) {
    private val writeLock = Any()
    private var closing = false

    fun upgrade() {
        val request = StringBuilder()
        val start = System.nanoTime()
        while (!request.endsWith("\r\n\r\n")) {
            if (request.length >= 8_192 || System.nanoTime() - start > 2_000_000_000L) throw IOException("bad WebSocket upgrade")
            val next = input.readUnsignedByte()
            if (next > 127) throw IOException("bad WebSocket upgrade")
            request.append(next.toChar())
        }
        val lines = request.toString().removeSuffix("\r\n\r\n").split("\r\n")
        val first = lines.first().split(' ')
        if (first.size != 3 || first[0] != "GET" || !first[1].startsWith('/') || first[2] != "HTTP/1.1") {
            throw IOException("bad WebSocket request")
        }
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon <= 0) throw IOException("bad WebSocket header")
            val name = line.substring(0, colon).lowercase()
            val value = line.substring(colon + 1).trim()
            headers[name] = headers[name]?.let { "$it,$value" } ?: value
        }

        val key = headers["sec-websocket-key"] ?: throw IOException("missing WebSocket key")
        val raw = try { Base64.getDecoder().decode(key) } catch (_: IllegalArgumentException) { throw IOException("bad WebSocket key") }
        if (raw.size != 16 || headers["host"].isNullOrEmpty() || headers["sec-websocket-version"] != "13" ||
            !headers["upgrade"].hasToken("websocket") || !headers["connection"].hasToken("upgrade")
        ) throw IOException("bad WebSocket upgrade")
        val accept = MessageDigest.getInstance("SHA-1").digest((key + GUID).encodeToByteArray())
        output.writeBytes("HTTP/1.1 101 Switching Protocols\r\n")
        output.writeBytes("Upgrade: websocket\r\nConnection: Upgrade\r\n")
        output.writeBytes("Sec-WebSocket-Accept: ${Base64.getEncoder().encodeToString(accept)}\r\n\r\n")
        output.flush()
    }

    override fun read(): ByteArray? {
        var parts: ByteArrayOutputStream? = null
        while (true) {
            val flags = input.readUnsignedByte()
            val size = input.readUnsignedByte()
            val opcode = flags and 15
            val final = flags and 128 != 0
            if (flags and 112 != 0 || size and 128 == 0) throw IOException("bad WebSocket flags")
            val marker = size and 127
            val length = when (marker) {
                126 -> input.readUnsignedShort().toLong()
                127 -> input.readLong()
                else -> marker.toLong()
            }
            if (length < 0 || marker == 126 && length < 126 || marker == 127 && length < 65_536 ||
                opcode >= 8 && (!final || length > 125) || length > MAX_REQUEST - (parts?.size() ?: 0)
            ) throw IOException("bad WebSocket length")
            val mask = ByteArray(4).also(input::readFully)
            val bytes = ByteArray(length.toInt()).also(input::readFully)
            for (i in bytes.indices) bytes[i] = (bytes[i].toInt() xor mask[i and 3].toInt()).toByte()
            when (opcode) {
                BINARY -> {
                    if (parts != null) throw IOException("unexpected WebSocket data")
                    if (final) return bytes
                    parts = ByteArrayOutputStream().apply { write(bytes) }
                }
                CONTINUATION -> {
                    val message = parts ?: throw IOException("unexpected WebSocket continuation")
                    message.write(bytes)
                    if (final) return message.toByteArray()
                }
                CLOSE -> {
                    if (bytes.size == 1) throw IOException("bad WebSocket close")
                    synchronized(writeLock) { writeClose(bytes) }
                    return null
                }
                PING -> synchronized(writeLock) { if (!closing) frame(PONG, bytes) }
                PONG -> Unit
                else -> throw IOException("unsupported WebSocket frame")
            }
        }
    }

    override fun write(bytes: ByteArray) {
        synchronized(writeLock) { if (!closing) frame(BINARY, bytes) }
    }

    override fun flush() = Unit

    override fun finish() = synchronized(writeLock) { writeClose(byteArrayOf(3, 232.toByte())) }

    private fun writeClose(bytes: ByteArray) {
        if (closing) return
        closing = true
        frame(CLOSE, bytes)
    }

    private fun frame(opcode: Int, bytes: ByteArray) {
        output.writeByte(128 or opcode)
        when {
            bytes.size < 126 -> output.writeByte(bytes.size)
            bytes.size <= 65_535 -> {
                output.writeByte(126)
                output.writeShort(bytes.size)
            }
            else -> {
                output.writeByte(127)
                output.writeLong(bytes.size.toLong())
            }
        }
        output.write(bytes)
        output.flush()
    }

    private fun String?.hasToken(token: String): Boolean =
        this?.split(',')?.any { it.trim().equals(token, ignoreCase = true) } == true

    private companion object {
        const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        const val CONTINUATION = 0
        const val BINARY = 2
        const val CLOSE = 8
        const val PING = 9
        const val PONG = 10
        // Only servers send saves and pack parts. Player requests are small.
        const val MAX_REQUEST = 1 shl 20
    }
}
