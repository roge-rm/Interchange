package com.rm.interchange.map

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.image.BufferedImage

internal actual fun imageBitmapOf(pixels: IntArray, width: Int, height: Int): ImageBitmap =
    BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
        setRGB(0, 0, width, height, pixels, 0, width)
    }.toComposeImageBitmap()

internal actual fun heapBytes(): Long = Runtime.getRuntime().maxMemory()

internal actual fun sameImage(a: ImageBitmap, b: ImageBitmap): Boolean {
    if (a === b) return true
    if (a.width != b.width || a.height != b.height) return false
    val x = IntArray(a.width)
    val y = IntArray(b.width)
    for (row in 0 until a.height) {
        a.readPixels(x, startY = row, height = 1)
        b.readPixels(y, startY = row, height = 1)
        if (!x.contentEquals(y)) return false
    }
    return true
}

internal actual fun ImageBitmap.readMapPixels(pixels: IntArray, x: Int, y: Int, width: Int, height: Int) =
    readPixels(pixels, x, y, width, height)
