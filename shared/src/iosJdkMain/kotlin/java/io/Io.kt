package java.io

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.set
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.readBytes
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.mkdir
import platform.posix.remove
import platform.posix.rename
import platform.posix.unlink

open class IOException(message: String? = null, cause: Throwable? = null) : Exception(message, cause) {
    constructor(message: String?) : this(message, null)
}
class EOFException(message: String? = null) : IOException(message)
class FileNotFoundException(message: String? = null) : IOException(message)
open class InterruptedIOException(message: String? = null) : IOException(message)

abstract class InputStream : Closeable {
    abstract fun read(): Int
    open fun read(b: ByteArray): Int = read(b, 0, b.size)
    open fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val first = read()
        if (first < 0) return -1
        b[off] = first.toByte()
        var n = 1
        while (n < len) {
            val v = read()
            if (v < 0) break
            b[off + n] = v.toByte()
            n++
        }
        return n
    }
    open fun skip(n: Long): Long {
        var left = n
        val buf = ByteArray(minOf(n, 8192L).toInt().coerceAtLeast(1))
        while (left > 0) {
            val r = read(buf, 0, minOf(left, buf.size.toLong()).toInt())
            if (r < 0) break
            left -= r
        }
        return n - left
    }
    open fun available(): Int = 0
    override fun close() {}
    fun readBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        copyTo(out)
        return out.toByteArray()
    }
    fun copyTo(out: OutputStream, bufferSize: Int = 8192): Long {
        val buf = ByteArray(bufferSize)
        var total = 0L
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return total
    }
    open fun buffered(bufferSize: Int = 8192) = BufferedInputStream(this, bufferSize)
    inline fun <R> use(block: (InputStream) -> R): R {
        try { return block(this) } finally { close() }
    }
}

abstract class OutputStream : Closeable, Flushable {
    abstract fun write(b: Int)
    open fun write(b: ByteArray) = write(b, 0, b.size)
    open fun write(b: ByteArray, off: Int, len: Int) {
        for (i in 0 until len) write(b[off + i].toInt() and 0xff)
    }
    override fun flush() {}
    override fun close() {}
    open fun buffered(bufferSize: Int = 8192) = BufferedOutputStream(this, bufferSize)
}

interface Closeable : AutoCloseable { override fun close() }
interface Flushable { fun flush() }

class ByteArrayInputStream(private val buf: ByteArray, private val offset: Int = 0, length: Int = buf.size) : InputStream() {
    fun bufferedReader() = BufferedReader(this)
    private var pos = offset
    private val end = (offset + length).coerceAtMost(buf.size)
    override fun read(): Int = if (pos < end) buf[pos++].toInt() and 0xff else -1
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (pos >= end) return -1
        val n = minOf(len, end - pos)
        buf.copyInto(b, off, pos, pos + n)
        pos += n
        return n
    }
    override fun available(): Int = end - pos
}

class ByteArrayOutputStream(size: Int = 32) : OutputStream() {
    private var buf = ByteArray(size.coerceAtLeast(32))
    private var count = 0
    override fun write(b: Int) {
        grow(count + 1)
        buf[count++] = b.toByte()
    }
    override fun write(b: ByteArray, off: Int, len: Int) {
        grow(count + len)
        b.copyInto(buf, count, off, off + len)
        count += len
    }
    fun toByteArray(): ByteArray = buf.copyOf(count)
    fun size() = count
    fun reset() { count = 0 }
    override fun toString() = toByteArray().decodeToString()
    fun toString(charset: String) = toString()
    private fun grow(need: Int) {
        if (need <= buf.size) return
        buf = buf.copyOf(maxOf(buf.size * 2, need))
    }
}

class BufferedInputStream(private val inner: InputStream, size: Int = 8192) : InputStream() {
    private val buf = ByteArray(size)
    private var pos = 0
    private var end = 0
    override fun read(): Int {
        if (pos >= end) fill()
        return if (pos >= end) -1 else buf[pos++].toInt() and 0xff
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (pos >= end) {
            if (len >= buf.size) return inner.read(b, off, len)
            fill()
            if (pos >= end) return -1
        }
        val n = minOf(len, end - pos)
        buf.copyInto(b, off, pos, pos + n)
        pos += n
        return n
    }
    override fun available() = (end - pos) + inner.available()
    override fun close() = inner.close()
    private fun fill() {
        end = inner.read(buf).coerceAtLeast(0)
        pos = 0
    }
}

class BufferedOutputStream(private val inner: OutputStream, size: Int = 8192) : OutputStream() {
    private val buf = ByteArray(size)
    private var count = 0
    override fun write(b: Int) {
        if (count >= buf.size) flushBuffer()
        buf[count++] = b.toByte()
    }
    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len >= buf.size) {
            flushBuffer(); inner.write(b, off, len); return
        }
        if (count + len > buf.size) flushBuffer()
        b.copyInto(buf, count, off, off + len)
        count += len
    }
    override fun flush() { flushBuffer(); inner.flush() }
    override fun close() { flush(); inner.close() }
    private fun flushBuffer() {
        if (count > 0) { inner.write(buf, 0, count); count = 0 }
    }
}

class InputStreamReader(private val input: InputStream, charset: String = "UTF-8") {
    // The start of a character whose other bytes haven't come yet.
    private var held = ByteArray(0)

    fun read(cbuf: CharArray, off: Int, len: Int): Int {
        while (true) {
            val bytes = ByteArray(len)
            val n = input.read(bytes, 0, len - held.size)
            if (n < 0 && held.isEmpty()) return -1
            val all = if (n > 0) held + bytes.copyOf(n) else held
            val whole = if (n < 0) all.size else wholeCharacters(all)
            held = all.copyOfRange(whole, all.size)
            if (whole == 0) continue
            val chars = all.decodeToString(0, whole).toCharArray()
            chars.copyInto(cbuf, off)
            return chars.size
        }
    }

    /** How many bytes of [b] are complete UTF-8 characters. */
    private fun wholeCharacters(b: ByteArray): Int {
        for (back in 1..minOf(3, b.size)) {
            val v = b[b.size - back].toInt() and 0xff
            if (v and 0xC0 == 0x80) continue
            val size = when { v >= 0xF0 -> 4; v >= 0xE0 -> 3; v >= 0xC0 -> 2; else -> 1 }
            return if (size > back) b.size - back else b.size
        }
        return b.size
    }

    fun close() = input.close()
}

class BufferedReader(private val reader: InputStreamReader) {
    constructor(input: InputStream) : this(InputStreamReader(input))
    private val pending = StringBuilder()
    private var eof = false
    fun readLine(): String? {
        while (true) {
            val nl = pending.indexOf('\n')
            if (nl >= 0) {
                val line = pending.substring(0, nl).removeSuffix("\r")
                pending.deleteRange(0, nl + 1)
                return line
            }
            if (eof) {
                if (pending.isEmpty()) return null
                val line = pending.toString().removeSuffix("\r")
                pending.clear()
                return line
            }
            val buf = CharArray(1024)
            val n = reader.read(buf, 0, buf.size)
            if (n < 0) eof = true else pending.appendRange(buf, 0, n)
        }
    }
    inline fun useLines(block: (Sequence<String>) -> Unit) {
        val lines = generateSequence { readLine() }
        block(lines)
    }
    fun readText(): String {
        val buf = CharArray(1024)
        while (!eof) {
            val n = reader.read(buf, 0, buf.size)
            if (n < 0) eof = true else pending.appendRange(buf, 0, n)
        }
        return pending.toString().also { pending.clear() }
    }
    fun close() = reader.close()
}

class OutputStreamWriter(private val out: OutputStream) {
    fun write(text: String) {
        val bytes = text.encodeToByteArray()
        out.write(bytes)
    }
    fun flush() = out.flush()
    fun close() { flush(); out.close() }
}

class PrintWriter(private val out: OutputStream, private val autoFlush: Boolean = false) : Closeable {
    constructor(writer: OutputStreamWriter, autoFlush: Boolean = false) : this(ByteArrayOutputStream(), autoFlush)
    fun println(text: String = "") {
        val bytes = (text + "\n").encodeToByteArray()
        out.write(bytes)
        if (autoFlush) out.flush()
    }
    fun print(text: String) { out.write(text.encodeToByteArray()) }
    fun checkError() = false
    fun flush() = out.flush()
    override fun close() { flush(); out.close() }
}

@OptIn(ExperimentalForeignApi::class)
class FileInputStream(file: File) : InputStream() {
    private val fp = fopen(file.path, "rb") ?: throw FileNotFoundException(file.path)
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) == 1) one[0].toInt() and 0xff else -1
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int = memScoped {
        if (len == 0) return 0
        val tmp = allocArray<ByteVar>(len)
        val n = fread(tmp, 1u, len.toULong(), fp).toInt()
        if (n <= 0) return -1
        tmp.readBytes(n).copyInto(b, off)
        n
    }
    override fun close() { fclose(fp) }
}

@OptIn(ExperimentalForeignApi::class)
class FileOutputStream(file: File, append: Boolean = false) : OutputStream() {
    private val fp = fopen(file.path, if (append) "ab" else "wb") ?: throw FileNotFoundException(file.path)
    override fun write(b: Int) { write(byteArrayOf(b.toByte())) }
    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len == 0) return
        memScoped {
            val tmp = allocArray<ByteVar>(len)
            for (i in 0 until len) tmp[i] = b[off + i]
            if (fwrite(tmp, 1u, len.toULong(), fp) != len.toULong()) throw IOException("Could not write (storage full?)")
        }
    }
    override fun flush() {}
    override fun close() { fclose(fp) }
}

@OptIn(ExperimentalForeignApi::class)
class RandomAccessFile(file: File, mode: String) : Closeable {
    private val fp = fopen(file.path, if ("w" in mode) "r+b" else "rb") ?: throw FileNotFoundException(file.path)
    fun seek(pos: Long) { fseek(fp, pos, SEEK_SET) }
    fun length(): Long {
        val here = ftell(fp)
        fseek(fp, 0, SEEK_END)
        val end = ftell(fp)
        fseek(fp, here, SEEK_SET)
        return end
    }
    fun read(b: ByteArray, off: Int = 0, len: Int = b.size): Int = memScoped {
        val tmp = allocArray<ByteVar>(len)
        val n = fread(tmp, 1u, len.toULong(), fp).toInt()
        if (n <= 0) return -1
        tmp.readBytes(n).copyInto(b, off)
        n
    }
    fun readFully(b: ByteArray) {
        var off = 0
        while (off < b.size) {
            val n = read(b, off, b.size - off)
            if (n < 0) throw EOFException()
            off += n
        }
    }
    override fun close() { fclose(fp) }
}

@OptIn(ExperimentalForeignApi::class)
class File : Comparable<File> {
    val path: String

    constructor(path: String) { this.path = path }
    constructor(parent: String, child: String) { this.path = join(parent, child) }
    constructor(parent: File?, child: String) { this.path = if (parent == null) child else join(parent.path, child) }
    constructor(uri: java.net.URI) { this.path = uri.path }

    val name: String get() = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }
    val parent: String? get() {
        val trimmed = path.trimEnd('/')
        val i = trimmed.lastIndexOf('/')
        return when {
            i < 0 -> null
            i == 0 -> "/"
            else -> trimmed.substring(0, i)
        }
    }
    val parentFile: File? get() = parent?.let(::File)
    val absolutePath: String get() = absoluteFile.path
    val absoluteFile: File get() = if (path.startsWith("/")) this else File(NSFileManager.defaultManager.currentDirectoryPath, path)
    val extension: String get() = name.substringAfterLast('.', "")
    val nameWithoutExtension: String get() = name.substringBeforeLast('.')

    fun exists() = NSFileManager.defaultManager.fileExistsAtPath(path)
    val isFile: Boolean get() = exists() && !isDirectory
    val isDirectory: Boolean get() {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, null)
        return attrs?.get("NSFileType") == "NSFileTypeDirectory"
    }
    val isAbsolute: Boolean get() = path.startsWith("/")
    fun isAbsolute() = isAbsolute
    fun length(): Long {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, null) ?: return 0
        return number(attrs["NSFileSize"])
    }
    fun lastModified(): Long {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, null) ?: return 0
        val date = attrs["NSFileModificationDate"] as? platform.Foundation.NSDate ?: return 0
        return (date.timeIntervalSince1970 * 1000.0).toLong()
    }
    fun mkdir() = NSFileManager.defaultManager.createDirectoryAtPath(path, false, null, null)
    fun mkdirs() = NSFileManager.defaultManager.createDirectoryAtPath(path, true, null, null)
    // A folder only when it is empty, as on the JVM; NSFileManager would take everything in it along.
    fun delete(): Boolean = remove(path) == 0
    fun deleteRecursively(): Boolean {
        if (!exists()) return true
        return NSFileManager.defaultManager.removeItemAtPath(path, null)
    }
    fun renameTo(dest: File): Boolean = rename(path, dest.path) == 0
    fun listFiles(): Array<File>? {
        val names = NSFileManager.defaultManager.contentsOfDirectoryAtPath(path, null) ?: return null
        return names.map { File(this, it as String) }.toTypedArray()
    }
    fun list(): Array<String>? = listFiles()?.map { it.name }?.toTypedArray()
    fun walkTopDown(): Sequence<File> = sequence {
        yield(this@File)
        if (isDirectory) listFiles()?.forEach { yieldAll(it.walkTopDown()) }
    }
    fun copyTo(target: File, overwrite: Boolean = false): File {
        if (overwrite && target.exists()) target.delete()
        target.parentFile?.mkdirs()
        if (!NSFileManager.defaultManager.copyItemAtPath(path, target.path, null)) throw IOException("Could not copy $path")
        return target
    }
    fun resolve(child: String) = File(join(path, child))
    fun normalize(): File {
        val parts = mutableListOf<String>()
        val abs = absolutePath
        for (p in abs.split('/')) {
            when (p) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts += p
            }
        }
        return File("/" + parts.joinToString("/"))
    }
    fun toPath() = java.nio.file.Path(path)
    fun toURI() = java.net.URI("file://$absolutePath")
    fun setLastModified(time: Long) = true
    fun printWriter() = PrintWriter(FileOutputStream(this))
    fun inputStream() = FileInputStream(this)
    fun outputStream() = FileOutputStream(this)
    fun bufferedReader() = BufferedReader(FileInputStream(this))
    fun readText(): String = NSString.create(contentsOfFile = path, encoding = NSUTF8StringEncoding, error = null) as String?
        ?: inputStream().use { it.readBytes().decodeToString() }
    fun writeText(text: String) {
        parentFile?.mkdirs()
        if (!(text as NSString).writeToFile(path, true, NSUTF8StringEncoding, null)) throw IOException("Could not write $path")
    }
    fun readBytes(): ByteArray = FileInputStream(this).use { it.readBytes() }
    fun writeBytes(bytes: ByteArray) {
        parentFile?.mkdirs()
        FileOutputStream(this).use { it.write(bytes) }
    }
    fun appendText(text: String) { FileOutputStream(this, append = true).use { it.write(text.encodeToByteArray()) } }
    fun canRead() = exists()
    fun canWrite() = parentFile?.exists() != false
    fun setReadable(on: Boolean, ownerOnly: Boolean = false) = true
    fun setWritable(on: Boolean, ownerOnly: Boolean = false) = true
    fun setExecutable(on: Boolean, ownerOnly: Boolean = false) = true
    fun createNewFile(): Boolean { if (exists()) return false; writeText(""); return true }
    val usableSpace: Long get() = space("NSFileSystemFreeSize")
    val totalSpace: Long get() = space("NSFileSystemSize")
    val freeSpace: Long get() = usableSpace
    private fun space(key: String): Long {
        val attrs = NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null) ?: return 0
        return number(attrs[key])
    }
    // File sizes are unsigned in Foundation; those don't count as Number in Kotlin.
    private fun number(value: Any?): Long = when (value) {
        is Number -> value.toLong()
        is ULong -> value.toLong()
        else -> 0L
    }
    override fun compareTo(other: File) = path.compareTo(other.path)
    override fun equals(other: Any?) = other is File && other.path == path
    override fun hashCode() = path.hashCode()
    override fun toString() = path

    companion object {
        const val separator = "/"
        const val separatorChar = '/'
        const val pathSeparator = ":"
        internal fun join(parent: String, child: String): String {
            if (child.startsWith("/")) return child
            if (parent.isEmpty()) return child
            return if (parent.endsWith("/")) parent + child else "$parent/$child"
        }
        fun createTempFile(prefix: String, suffix: String, directory: File? = null): File {
            val dir = directory ?: File(platform.Foundation.NSTemporaryDirectory())
            dir.mkdirs()
            val file = File(dir, prefix + platform.Foundation.NSDate().timeIntervalSince1970.toLong() * 1000 + suffix)
            file.writeText("")
            return file
        }
    }
}

typealias DataInputStream = java.net.DataInputStream
typealias DataOutputStream = java.net.DataOutputStream

inline fun <T : Closeable, R> T.use(block: (T) -> R): R {
    try {
        return block(this)
    } finally {
        close()
    }
}
