@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package java.nio.file

import java.io.File
import java.io.IOException
import platform.Foundation.NSFileManager

class Path(val path: String) {
    fun toFile() = File(path)
    override fun toString() = path
}

enum class StandardCopyOption { REPLACE_EXISTING, ATOMIC_MOVE, COPY_ATTRIBUTES }
enum class LinkOption { NOFOLLOW_LINKS }
enum class StandardOpenOption { READ, WRITE, CREATE, TRUNCATE_EXISTING }

object Files {
    fun move(from: Path, to: Path, vararg options: StandardCopyOption): Path {
        val fm = NSFileManager.defaultManager
        if (StandardCopyOption.REPLACE_EXISTING in options && fm.fileExistsAtPath(to.path)) {
            fm.removeItemAtPath(to.path, null)
        }
        File(to.path).parentFile?.mkdirs()
        if (!fm.moveItemAtPath(from.path, to.path, null)) throw IOException("Could not move ${from.path}")
        return to
    }
    fun copy(from: Path, to: Path, vararg options: StandardCopyOption): Path {
        File(from.path).copyTo(File(to.path), overwrite = StandardCopyOption.REPLACE_EXISTING in options)
        return to
    }
    fun deleteIfExists(path: Path) = File(path.path).let { if (it.exists()) it.delete() else false }
    fun exists(path: Path) = File(path.path).exists()
    fun createDirectories(path: Path) { File(path.path).mkdirs() }
    fun readAllBytes(path: Path) = File(path.path).readBytes()
    fun write(path: Path, bytes: ByteArray) { File(path.path).writeBytes(bytes) }
    fun createTempFile(dir: Path, prefix: String, suffix: String): Path {
        val file = File.createTempFile(prefix, suffix, File(dir.path))
        return file.toPath()
    }
}

class ByteBuffer private constructor(private val bytes: ByteArray, private var order: ByteOrder = ByteOrder.BIG_ENDIAN) {
    private var pos = 0
    fun order(order: ByteOrder) = apply { this.order = order }
    fun put(b: Byte) = apply { bytes[pos++] = b }
    fun put(src: ByteArray) = apply { src.copyInto(bytes, pos); pos += src.size }
    fun putInt(value: Int) = apply {
        if (order == ByteOrder.BIG_ENDIAN) {
            bytes[pos++] = (value ushr 24).toByte(); bytes[pos++] = (value ushr 16).toByte()
            bytes[pos++] = (value ushr 8).toByte(); bytes[pos++] = value.toByte()
        } else {
            bytes[pos++] = value.toByte(); bytes[pos++] = (value ushr 8).toByte()
            bytes[pos++] = (value ushr 16).toByte(); bytes[pos++] = (value ushr 24).toByte()
        }
    }
    fun putLong(value: Long) = apply {
        if (order == ByteOrder.BIG_ENDIAN) {
            for (i in 7 downTo 0) bytes[pos++] = (value ushr (i * 8)).toByte()
        } else {
            for (i in 0..7) bytes[pos++] = (value ushr (i * 8)).toByte()
        }
    }
    fun get(): Byte = bytes[pos++]
    fun getInt(): Int {
        val b0 = bytes[pos++].toInt() and 0xff
        val b1 = bytes[pos++].toInt() and 0xff
        val b2 = bytes[pos++].toInt() and 0xff
        val b3 = bytes[pos++].toInt() and 0xff
        return if (order == ByteOrder.BIG_ENDIAN) (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        else (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
    }
    fun array() = bytes
    fun position() = pos
    companion object {
        fun wrap(bytes: ByteArray) = ByteBuffer(bytes)
        fun allocate(size: Int) = ByteBuffer(ByteArray(size))
    }
}

enum class ByteOrder { BIG_ENDIAN, LITTLE_ENDIAN }
