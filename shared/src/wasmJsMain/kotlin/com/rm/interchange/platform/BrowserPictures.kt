package com.rm.interchange.platform

import com.rm.interchange.sim.Picture
import com.rm.interchange.sim.Pictures
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

internal object BrowserPictures : Pictures {
    override fun decode(png: ByteArray): Picture {
        val image = Image.makeFromEncoded(png)
        val bitmap = Bitmap()
        try {
            val width = image.width
            val height = image.height
            val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
            check(bitmap.allocPixels(info))
            check(image.readPixels(bitmap)) { "Could not read picture" }
            val rgba = checkNotNull(bitmap.readPixels(info, width * 4, 0, 0))
            return Picture(width, height, IntArray(width * height) { i ->
                val at = i * 4
                ((rgba[at + 3].toInt() and 255) shl 24) or ((rgba[at].toInt() and 255) shl 16) or
                    ((rgba[at + 1].toInt() and 255) shl 8) or (rgba[at + 2].toInt() and 255)
            })
        } finally {
            bitmap.close()
            image.close()
        }
    }

    override fun encode(picture: Picture): ByteArray {
        val info = ImageInfo(picture.width, picture.height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
        val rgba = ByteArray(picture.argb.size * 4)
        for (i in picture.argb.indices) {
            val p = picture.argb[i]
            val at = i * 4
            rgba[at] = (p ushr 16).toByte()
            rgba[at + 1] = (p ushr 8).toByte()
            rgba[at + 2] = p.toByte()
            rgba[at + 3] = (p ushr 24).toByte()
        }
        val bitmap = Bitmap()
        try {
            check(bitmap.installPixels(info, rgba, picture.width * 4))
            val image = Image.makeFromBitmap(bitmap)
            try {
                val encoded = checkNotNull(image.encodeToData(EncodedImageFormat.PNG))
                try {
                    return encoded.bytes
                } finally {
                    encoded.close()
                }
            } finally {
                image.close()
            }
        } finally {
            bitmap.close()
        }
    }
}
