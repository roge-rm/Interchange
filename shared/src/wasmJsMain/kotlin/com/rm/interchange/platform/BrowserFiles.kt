@file:OptIn(ExperimentalWasmJsInterop::class, UnsafeWasmMemoryApi::class)

package com.rm.interchange.platform

import kotlinx.coroutines.await
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.Promise
import kotlin.wasm.unsafe.UnsafeWasmMemoryApi
import kotlin.wasm.unsafe.withScopedMemoryAllocator

/** IndexedDB keeps byte arrays whole and has room for saves larger than localStorage's quota. */
internal class BrowserFiles(private val store: JsAny) : Files {
    override fun write(name: String, data: ByteArray) = writeFile(store, name, browserBytes(data))

    override fun read(name: String): ByteArray? = readFile(store, name)?.let(::kotlinBytes)

    override fun delete(name: String) = deleteFile(store, name)

    override fun list(prefix: String): List<String> {
        val names = fileNames(store, prefix)
        return List(arraySize(names)) { stringAt(names, it) }
    }

    override fun modified(name: String): Long = fileTime(store, name).toLong()

    companion object {
        suspend fun open(): BrowserFiles = BrowserFiles(openFiles().await<JsAny>())
    }
}

internal fun browserBytes(data: ByteArray): JsAny = withScopedMemoryAllocator { allocator ->
    val buffer = allocator.allocate(data.size)
    for (i in data.indices) (buffer + i).storeByte(data[i])
    bytesFromWasm(buffer.address.toInt(), data.size)
}

internal fun kotlinBytes(bytes: JsAny): ByteArray = withScopedMemoryAllocator { allocator ->
    val size = arraySize(bytes)
    val buffer = allocator.allocate(size)
    bytesToWasm(bytes, buffer.address.toInt(), size)
    ByteArray(size) { (buffer + it).loadByte() }
}

private fun bytesFromWasm(at: Int, size: Int): JsAny =
    js("new Uint8Array(wasmExports.memory.buffer, at, size).slice()")

private fun bytesToWasm(bytes: JsAny, at: Int, size: Int): Unit =
    js("new Uint8Array(wasmExports.memory.buffer, at, size).set(bytes)")

private fun arraySize(array: JsAny): Int = js("array.length")

private fun stringAt(array: JsAny, i: Int): String = js("array[i]")

private fun openFiles(): Promise<JsAny> = js("""new Promise((resolve, reject) => {
    const request = indexedDB.open('interchange', 1);
    request.onupgradeneeded = () => request.result.createObjectStore('files', { keyPath: 'name' });
    request.onerror = () => reject(request.error);
    request.onsuccess = () => {
        const db = request.result;
        const read = db.transaction('files').objectStore('files').getAll();
        read.onerror = () => reject(read.error);
        read.onsuccess = () => {
            const files = new Map(read.result.map(row => [row.name, row]));
            const pending = new Map();
            const status = document.getElementById('storage-status');
            const text = document.getElementById('storage-message');
            const retry = document.getElementById('storage-retry');
            const download = document.getElementById('storage-download');
            let active = false;
            let queued = false;
            let url;
            function clearStatus() {
                status.hidden = true;
                if (url) URL.revokeObjectURL(url);
                url = undefined;
            }
            function showFailure(error) {
                console.error('Interchange could not write browser storage', error);
                clearStatus();
                const french = navigator.languages[0]?.startsWith('fr');
                text.textContent = french
                    ? 'Des fichiers sont conservés dans cet onglet seulement.'
                    : 'Some files are only in this tab.';
                retry.textContent = french ? 'Réessayer' : 'Retry';
                download.textContent = french ? 'Télécharger une copie' : 'Download a copy';
                const save = [...pending.values()]
                    .filter(row => row && row.name.match(/\.(ichg|ichscn)$/))
                    .sort((a, b) => b.modified - a.modified)[0];
                download.hidden = !save;
                if (save) {
                    url = URL.createObjectURL(new Blob([save.data], { type: 'application/octet-stream' }));
                    download.href = url;
                    download.download = save.name;
                }
                status.hidden = false;
            }
            function flush() {
                queued = false;
                if (active || !pending.size) return;
                const taking = new Map(pending);
                pending.clear();
                active = true;
                const failed = error => {
                    active = false;
                    for (const [name, row] of taking) {
                        if (!pending.has(name)) pending.set(name, row);
                    }
                    showFailure(error);
                };
                let transaction;
                try {
                    transaction = db.transaction('files', 'readwrite');
                    transaction.oncomplete = () => {
                        active = false;
                        clearStatus();
                        schedule();
                    };
                    transaction.onabort = () => failed(transaction.error);
                    const store = transaction.objectStore('files');
                    for (const [name, row] of taking) {
                        if (row) store.put(row);
                        else store.delete(name);
                    }
                } catch (error) {
                    if (transaction) {
                        transaction.onabort = () => failed(error);
                        transaction.abort();
                    } else failed(error);
                }
            }
            function schedule() {
                if (queued || active || !pending.size) return;
                queued = true;
                queueMicrotask(flush);
            }
            retry.onclick = schedule;
            resolve({
                files,
                change(name, data) {
                    const row = data == null ? null : { name, data, modified: Date.now() };
                    if (row) files.set(name, row);
                    else files.delete(name);
                    pending.set(name, row);
                    schedule();
                }
            });
        };
    };
})""")

private fun writeFile(store: JsAny, name: String, data: JsAny): Unit = js("store.change(name, data)")

private fun readFile(store: JsAny, name: String): JsAny? = js("store.files.get(name)?.data ?? null")

private fun deleteFile(store: JsAny, name: String): Unit = js("store.change(name, null)")

private fun fileNames(store: JsAny, prefix: String): JsAny = js(
    "Array.from(store.files.values()).filter(row => row.name.startsWith(prefix)).sort((a, b) => b.modified - a.modified).map(row => row.name)",
)

private fun fileTime(store: JsAny, name: String): Double = js("store.files.get(name)?.modified ?? 0")
