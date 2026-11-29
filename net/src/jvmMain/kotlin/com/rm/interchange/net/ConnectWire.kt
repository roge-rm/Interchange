package com.rm.interchange.net

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

actual open class NetworkFailure actual constructor(message: String) : IOException(message)

actual suspend fun connectWire(host: String, port: Int, beat: Heartbeat): WireConnection =
    suspendCancellableCoroutine { continuation ->
        // Connecting is bounded by the socket's timeout. Close it if cancellation wins the handoff.
        kotlinx.coroutines.CoroutineScope(continuation.context).launch(Dispatchers.IO) {
            try {
                val connection = Connection.connect(host, port, beat = beat)
                continuation.resume(connection) { _, cancelled, _ -> cancelled.cut() }
            } catch (e: IOException) {
                continuation.resumeWith(Result.failure(NetworkFailure(e.message ?: "couldn't connect")))
            }
        }
    }
