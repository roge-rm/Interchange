package com.rm.interchange.desktop

import com.rm.interchange.platform.Files
import com.rm.interchange.platform.Picker
import com.rm.interchange.sim.Packs
import com.rm.interchange.sim.Picture
import com.rm.interchange.sim.Pictures
import java.awt.FileDialog
import java.awt.Frame
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.name
import java.nio.file.Files as Disk

internal fun dataFolder(): Path {
    val home = Path(System.getProperty("user.home"))
    fun env(name: String) = System.getenv(name)?.takeIf(String::isNotBlank)?.let { Path(it) }?.takeIf { it.isAbsolute }
    return if (System.getProperty("os.name").startsWith("Windows")) {
        (env("APPDATA") ?: home.resolve("AppData/Roaming")).resolve("Interchange")
    } else {
        (env("XDG_DATA_HOME") ?: home.resolve(".local/share")).resolve("interchange")
    }
}

internal class DesktopFiles(private val folder: Path) : Files {
    private fun path(name: String): Path {
        val relative = Path(name)
        require(relative.root == null && relative.nameCount == 1 && name != "." && name != "..")
        return folder.resolve(relative)
    }

    override fun write(name: String, data: ByteArray) {
        val dest = path(name)
        folder.createDirectories()
        val temp = Disk.createTempFile(folder, ".writing-", null)
        try {
            Disk.write(temp, data)
            try {
                Disk.move(temp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Disk.move(temp, dest, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Disk.deleteIfExists(temp)
        }
    }

    override fun read(name: String): ByteArray? = try {
        Disk.readAllBytes(path(name))
    } catch (_: NoSuchFileException) {
        null
    }

    override fun delete(name: String) { Disk.deleteIfExists(path(name)) }

    override fun list(prefix: String): List<String> {
        if (!folder.exists()) return emptyList()
        return Disk.newDirectoryStream(folder).use { entries ->
            entries.filter { Disk.isRegularFile(it) && !it.name.startsWith(".writing-") && it.name.startsWith(prefix) }
                .map { it.name to modified(it.name) }
                .sortedByDescending { it.second }.map { it.first }
        }
    }

    override fun modified(name: String): Long = try {
        Disk.getLastModifiedTime(path(name)).toMillis()
    } catch (_: NoSuchFileException) {
        0
    }
}

internal class DesktopPicker(private val parent: Frame) : Picker {
    override fun pickFile(onPicked: (ByteArray?) -> Unit) {
        val path = FileDialog(parent, null as String?, FileDialog.LOAD).let { dialog ->
            try {
                dialog.isVisible = true
                dialog.files.firstOrNull()?.toPath()
            } finally {
                dialog.dispose()
            }
        }
        if (path == null) {
            onPicked(null)
            return
        }
        Thread({
            val bytes = runCatching {
                Disk.newInputStream(path).use { stream ->
                    stream.readNBytes(Packs.MAX_TOTAL + 1).takeIf { it.size <= Packs.MAX_TOTAL }
                }
            }.getOrNull()
            SwingUtilities.invokeLater { onPicked(bytes) }
        }, "interchange-file").apply { isDaemon = true; start() }
    }
}

internal object DesktopPictures : Pictures {
    override fun decode(png: ByteArray): Picture {
        val image = png.inputStream().use(ImageIO::read) ?: throw IllegalArgumentException("not a picture")
        return Picture(image.width, image.height).also {
            image.getRGB(0, 0, image.width, image.height, it.argb, 0, image.width)
        }
    }

    override fun encode(picture: Picture): ByteArray {
        val image = BufferedImage(picture.width, picture.height, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, picture.width, picture.height, picture.argb, 0, picture.width)
        val out = ByteArrayOutputStream()
        check(ImageIO.write(image, "png", out))
        return out.toByteArray()
    }
}
