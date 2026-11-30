@file:OptIn(UnsafeWasmMemoryApi::class)

package com.rm.interchange.map

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ImageInfo
import kotlin.wasm.unsafe.UnsafeWasmMemoryApi
import kotlin.wasm.unsafe.withScopedMemoryAllocator

/**
 * Skia's own way in copies pixels a byte at a time, one call each, which takes
 * about 60 ms for a chunk. Instead the pixels are laid out in Kotlin's memory
 * as RGBA, and copied into the bitmap Skia allocated in one go.
 */
internal actual fun imageBitmapOf(pixels: IntArray, width: Int, height: Int): ImageBitmap {
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
    val target = bitmap.peekPixels()!!.addr
    val bytes = pixels.size * 4
    withScopedMemoryAllocator { allocator ->
        val buffer = allocator.allocate(bytes)
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p ushr 24
            // ARGB to the bytes R, G, B, A, with the alpha multiplied in as Skia wants it.
            val rgba = if (a == 255 || a == 0) {
                if (a == 0) 0 else (p and -0xff0100) or ((p shr 16) and 0xff) or ((p and 0xff) shl 16)
            } else {
                val r = ((p shr 16) and 0xff) * a / 255
                val g = ((p shr 8) and 0xff) * a / 255
                val b = (p and 0xff) * a / 255
                (a shl 24) or (b shl 16) or (g shl 8) or r
            }
            (buffer + i * 4).storeInt(rgba)
        }
        copyIntoSkia(loadedWasm, buffer.address.toInt(), target, bytes)
    }
    bitmap.notifyPixelsChanged()
    bitmap.setImmutable()
    return bitmap.asComposeImageBitmap()
}

/** Copies [bytes] from Kotlin's memory at [from] into Skia's at [to]. */
private fun copyIntoSkia(skia: JsAny, from: Int, to: Int, bytes: Int): Unit =
    js("new Uint8Array(skia._.memory.buffer, to, bytes).set(new Uint8Array(wasmExports.memory.buffer, from, bytes))")

internal actual fun heapBytes(): Long = browserHeapMb().toLong() * 1024 * 1024

internal actual fun sameImage(a: ImageBitmap, b: ImageBitmap): Boolean {
    if (a === b) return true
    if (a.width != b.width || a.height != b.height) return false
    val first = IntArray(a.width * a.height)
    val second = IntArray(first.size)
    a.readMapPixels(first)
    b.readMapPixels(second)
    return first.contentEquals(second)
}

internal fun browserHeapMb(): Int = js(
    "Math.min(1024, Math.floor((navigator.deviceMemory || 2) * 256))",
)

internal actual fun ImageBitmap.readMapPixels(pixels: IntArray, x: Int, y: Int, width: Int, height: Int) {
    val source = asSkiaBitmap().peekPixels()
    if (source == null) {
        readPixels(pixels, x, y, width, height)
        return
    }

    val target = Bitmap()
    try {
        // BGRA in little-endian memory is straight-alpha ARGB as an Int.
        val rows = minOf(128, height)
        val rowBytes = width * 4
        val info = ImageInfo(width, rows, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB)
        check(target.allocPixels(info, rowBytes))
        val destination = checkNotNull(target.peekPixels())
        try {
            val address = destination.addr
            withScopedMemoryAllocator { allocator ->
                val buffer = allocator.allocate(rows * rowBytes)
                for (row in 0 until height step rows) {
                    val count = minOf(rows, height - row)
                    val chunk = if (count == rows) info else info.withHeight(count)
                    check(source.readPixels(chunk, address, rowBytes, x, y + row))
                    copyFromSkia(loadedWasm, address, buffer.address.toInt(), count * rowBytes)
                    val start = row * width
                    for (i in 0 until width * count) pixels[start + i] = (buffer + i * 4).loadInt()
                }
            }
        } finally {
            destination.close()
        }
    } finally {
        target.close()
        source.close()
    }
}

private fun copyFromSkia(skia: JsAny, from: Int, to: Int, bytes: Int): Unit =
    js("new Uint8Array(wasmExports.memory.buffer, to, bytes).set(new Uint8Array(skia._.memory.buffer, from, bytes))")
