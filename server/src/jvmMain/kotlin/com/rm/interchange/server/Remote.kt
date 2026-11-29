package com.rm.interchange.server

import com.rm.interchange.net.Heartbeat
import com.rm.interchange.net.Message
import com.rm.interchange.sim.PackRef
import kotlinx.coroutines.runBlocking

fun Remote.Companion.look(host: String, port: Int, timeoutMillis: Long = 15_000): Message.Players =
    runBlocking { lookAsync(host, port, timeoutMillis) }

fun Remote.Companion.fetchPacks(
    host: String, port: Int, refs: List<PackRef>,
    progress: (PackRef, Int, Int) -> Unit = { _, _, _ -> }, cancelled: () -> Boolean = { false }, timeoutMillis: Long = 30_000,
): Map<PackRef, ByteArray> = runBlocking { fetchPacksAsync(host, port, refs, progress, cancelled, timeoutMillis) }

fun Remote.Companion.join(
    host: String, port: Int, hello: Message.Hello, timeoutMillis: Long = 60_000, beat: Heartbeat = Heartbeat(),
): Remote = runBlocking { joinAsync(host, port, hello, timeoutMillis, beat) }
