package com.rm.interchange.sim

import kotlinx.coroutines.await
import kotlin.js.Promise

actual object BaseData {
    private val files = mutableMapOf<String, ByteArray>()

    suspend fun load() {
        for (name in listOf("manifest.json", "vehicles.json", "houses.json", "industries.json")) {
            val bytes = fetchBytes("base/$name").await<JsAny>()
            files[name] = ByteArray(byteCount(bytes)) { byteAt(bytes, it).toByte() }
        }
    }

    actual fun read(name: String): ByteArray = files[name] ?: error("base/$name is missing from the game")
}

private fun fetchBytes(path: String): Promise<JsAny> = js("""
    fetch(path).then(response => {
        if (!response.ok) throw new Error('Could not read ' + path);
        return response.arrayBuffer();
    }).then(buffer => new Uint8Array(buffer))
""")


private fun byteCount(bytes: JsAny): Int = js("bytes.length")
private fun byteAt(bytes: JsAny, index: Int): Int = js("bytes[index]")

actual object Workers {
    actual val threads = 1

    actual fun run(pieces: Int, body: (Int) -> Unit) {
        repeat(pieces.coerceAtLeast(0), body)
    }
}

actual object DrawCache {
    actual fun carCurves(world: World): CarCurves =
        world.drawCurves ?: CarCurves(world).also { world.drawCurves = it }
}
