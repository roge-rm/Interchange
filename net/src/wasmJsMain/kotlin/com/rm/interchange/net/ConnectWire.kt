@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.rm.interchange.net

import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

actual open class NetworkFailure actual constructor(message: String) : Exception(message)

actual suspend fun connectWire(host: String, port: Int, beat: Heartbeat): WireConnection {
    if (!host.startsWith("ws://", ignoreCase = true) && !host.startsWith("wss://", ignoreCase = true)) {
        throw NetworkFailure("enter a ws:// or wss:// address")
    }
    val connection = try { BrowserConnection(host, beat) } catch (e: Exception) {
        throw NetworkFailure(e.message ?: "bad WebSocket address")
    }
    var ready = false
    try {
        if (withTimeoutOrNull(10_000) { connection.opened.await() } != true) {
            throw NetworkFailure("couldn't connect to $host")
        }
        ready = true
        return connection
    } finally {
        if (!ready) connection.cut()
    }
}

private class BrowserConnection(override val address: String, private val beat: Heartbeat) : WireConnection {
    override var onMessage: (Message) -> Unit = {}
    override var onClosed: (String) -> Unit = {}
    override var isClosed = false
        private set
    override val backlog: Long get() = buffered(socket).toLong()
    val opened = CompletableDeferred<Boolean>()
    private var receivedAt = TimeSource.Monotonic.markNow()
    private var sentAt = receivedAt
    private var heartbeat: Job? = null
    private var reason = "closed"

    private val socket = openSocket(
        address,
        { opened.complete(true) },
        ::received,
        { finish(reason) },
        { finish("WebSocket connection failed") },
    )

    override fun start() {
        if (isClosed) {
            onClosed(reason)
            return
        }
        heartbeat = CoroutineScope(Dispatchers.Main).launch {
            while (!isClosed) {
                delay(minOf(beat.pingMillis, beat.timeoutMillis.toLong()).coerceAtLeast(1))
                if (receivedAt.elapsedNow().inWholeMilliseconds >= beat.timeoutMillis) {
                    finish("timed out")
                } else if (sentAt.elapsedNow().inWholeMilliseconds >= beat.pingMillis) {
                    send(Message.Ping)
                }
            }
        }
    }

    private fun received(data: SocketBytes) {
        if (isClosed) return
        try {
            val size = byteCount(data)
            if (size !in 1..MAX_MESSAGE) throw NetworkFailure("a message of $size bytes")
            val message = Wire.decode(ByteArray(size) { index -> getByte(data, index).toByte() })
            receivedAt = TimeSource.Monotonic.markNow()
            if (message !== Message.Ping) onMessage(message)
        } catch (e: Exception) {
            finish(e.message ?: "bad WebSocket message")
        }
    }

    override fun send(m: Message) {
        if (isClosed) return
        try {
            val bytes = Wire.encode(m)
            val data = makeBytes(bytes.size)
            for (i in bytes.indices) putByte(data, i, bytes[i].toInt())
            sendSocket(socket, data)
            sentAt = TimeSource.Monotonic.markNow()
        } catch (e: Exception) {
            finish(e.message ?: "couldn't send WebSocket message")
        }
    }

    override fun close(why: String) = finish(why)

    override fun closeWith(m: Message, why: String) {
        send(m)
        close(why)
    }

    override fun cut() = close("cut")

    private fun finish(why: String) {
        if (isClosed) return
        reason = why
        isClosed = true
        heartbeat?.cancel()
        opened.complete(false)
        closeSocket(socket)
        onClosed(why)
    }
}

private external interface SocketHandle : JsAny
private external interface SocketBytes : JsAny

private fun openSocket(
    address: String, opened: () -> Unit, receive: (SocketBytes) -> Unit, closed: () -> Unit, failed: () -> Unit,
): SocketHandle = js("""{
    const socket = new WebSocket(address);
    socket.binaryType = 'arraybuffer';
    socket.onopen = opened;
    socket.onmessage = event => {
        if (event.data instanceof ArrayBuffer) receive(new Uint8Array(event.data));
        else failed();
    };
    socket.onclose = closed;
    socket.onerror = failed;
    return socket;
}""")

private fun makeBytes(size: Int): SocketBytes = js("new Uint8Array(size)")
private fun byteCount(data: SocketBytes): Int = js("data.length")
private fun getByte(data: SocketBytes, index: Int): Int = js("data[index]")
private fun putByte(data: SocketBytes, index: Int, value: Int): Unit = js("{ data[index] = value; }")
private fun buffered(socket: SocketHandle): Double = js("socket.bufferedAmount")
private fun sendSocket(socket: SocketHandle, data: SocketBytes): Unit = js("{ socket.send(data); }")
private fun closeSocket(socket: SocketHandle): Unit = js("{ socket.close(); }")
