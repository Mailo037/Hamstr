@file:OptIn(ExperimentalForeignApi::class)
package java.net

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.set
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.value
import platform.posix.AF_INET
import platform.posix.SOCK_DGRAM
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_RCVTIMEO
import platform.posix.SO_REUSEADDR
import platform.posix.accept
import platform.posix.bind
import platform.posix.close
import platform.posix.connect
import platform.posix.fd_set
import platform.posix.in_addr
import platform.posix.listen
import platform.posix.recv
import platform.posix.recvfrom
import platform.posix.send
import platform.posix.sendto
import platform.posix.setsockopt
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.timeval

open class SocketException(message: String? = null) : java.io.IOException(message)
class SocketTimeoutException(message: String? = null) : java.io.InterruptedIOException(message)
class UnknownHostException(message: String? = null) : java.io.IOException(message)
class BindException(message: String? = null) : SocketException(message)
class ConnectException(message: String? = null) : SocketException(message)

class URI(private val raw: String) {
    val scheme: String? get() = raw.substringBefore("://", "").ifEmpty { if (":" in raw.substringBefore("/")) raw.substringBefore(":") else null }
    val host: String? get() {
        val rest = raw.substringAfter("://", "")
        if (rest.isEmpty()) return null
        return rest.substringBefore("/").substringBefore("?").substringAfter("@").substringBefore(":")
    }
    val path: String get() {
        val rest = if ("://" in raw) raw.substringAfter("://").substringAfter("/", "") else raw
        return "/" + rest.substringBefore("?").substringBefore("#").trimStart('/')
    }
    val query: String? get() = raw.substringAfter("?", "").substringBefore("#").ifEmpty { null }
    val rawQuery: String? get() = query
    val rawPath: String get() = path
    val rawUserInfo: String? get() = null
    fun resolve(other: String) = URI(if (other.startsWith("http")) other else raw.substringBeforeLast('/') + "/" + other.trimStart('/'))
    val fragment: String? get() = raw.substringAfter("#", "").ifEmpty { null }
    val port: Int get() {
        val hostport = raw.substringAfter("://", "").substringBefore("/").substringAfter("@")
        return hostport.substringAfter(":", "").toIntOrNull() ?: -1
    }
    fun toURL() = URL(raw)
    override fun toString() = raw
    override fun equals(other: Any?) = other is URI && other.raw == raw
    override fun hashCode() = raw.hashCode()
    companion object {
        fun create(text: String) = URI(text)
    }
}

class URL(private val raw: String) {
    val host: String? get() = URI(raw).host
    val path: String get() = URI(raw).path
    val protocol: String get() = URI(raw).scheme ?: "https"
    fun openConnection(): URLConnection = HttpURLConnection(this)
    override fun toString() = raw
}

open class URLConnection(val url: URL) {
    open fun connect() {}
    open fun getInputStream(): java.io.InputStream = java.io.ByteArrayInputStream(ByteArray(0))
    companion object {
        fun guessContentTypeFromName(name: String) = URLConnectionGuess.guessContentTypeFromName(name)
    }
}

class HttpURLConnection(url: URL) : URLConnection(url) {
    var requestMethod: String = "GET"
    var connectTimeout: Int = 15_000
    var readTimeout: Int = 15_000
    var instanceFollowRedirects: Boolean = true
    var doInput: Boolean = true
    private val headers = LinkedHashMap<String, String>()
    private var body: ByteArray? = null
    private var code: Int = -1
    fun setRequestProperty(key: String, value: String) { headers[key] = value }
    fun setRequestMethod(method: String) { requestMethod = method }
    val responseCode: Int get() { ensure(); return code }
    override fun getInputStream(): java.io.InputStream { ensure(); return java.io.ByteArrayInputStream(body ?: ByteArray(0)) }
    val inputStream get() = getInputStream()
    fun getErrorStream(): java.io.InputStream? { ensure(); return if (code >= 400) java.io.ByteArrayInputStream(body ?: ByteArray(0)) else null }
    fun disconnect() {}
    fun getHeaderField(name: String) = headers[name]
    val contentLengthLong: Long get() { ensure(); return (body?.size ?: 0).toLong() }
    // No HTTP client behind it yet: failing says so, an empty 200 would pass for an answer.
    private fun ensure() {
        if (body == null) throw java.io.IOException("HttpURLConnection isn't there on iOS")
    }
}

class URLEncoder {
    companion object {
        fun encode(text: String, charset: String = "UTF-8"): String = buildString {
            for (b in text.encodeToByteArray()) {
                val v = b.toInt() and 0xff
                val c = v.toChar()
                when {
                    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in ".-*_" -> append(c)
                    c == ' ' -> append('+')
                    else -> append('%').append(v.toString(16).uppercase().padStart(2, '0'))
                }
            }
        }
    }
}
class URLDecoder {
    companion object {
        /** Byte by byte: a character outside ASCII is several escapes. */
        fun decode(text: String, charset: String = "UTF-8"): String {
            val out = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < text.length) {
                if (text[i] == '%') {
                    val v = text.substring(i + 1, minOf(i + 3, text.length)).takeIf { it.length == 2 }?.toIntOrNull(16)
                        ?: throw IllegalArgumentException("Bad escape in $text")
                    out.write(v)
                    i += 3
                } else if (text[i] == '+') {
                    out.write(' '.code)
                    i++
                } else {
                    val from = i
                    while (i < text.length && text[i] != '%' && text[i] != '+') i++
                    out.write(text.substring(from, i).encodeToByteArray())
                }
            }
            return out.toString()
        }
    }
}
class URLConnectionDummy
object URLConnectionGuess {
    fun guessContentTypeFromName(name: String) = when (name.substringAfterLast('.').lowercase()) {
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        else -> "application/octet-stream"
    }
}

open class InetAddress(val hostAddress: String, val hostName: String = hostAddress) {
    val address: ByteArray get() = hostAddress.split('.').map { it.toInt().toByte() }.toByteArray()
    val isLoopbackAddress get() = hostAddress.startsWith("127.")
    val isAnyLocalAddress get() = hostAddress == "0.0.0.0"
    val isSiteLocalAddress get() = hostAddress.startsWith("10.") || hostAddress.startsWith("192.168.") || hostAddress.startsWith("172.")
    val isLinkLocalAddress get() = hostAddress.startsWith("169.254.")
    override fun toString() = "$hostName/$hostAddress"
    companion object {
        fun getByName(host: String) = InetAddress(if (host == "localhost") "127.0.0.1" else host, host)
        fun getLocalHost() = InetAddress("127.0.0.1", "localhost")
        fun getByAddress(bytes: ByteArray) = InetAddress(bytes.joinToString(".") { (it.toInt() and 0xff).toString() })
    }
}
class Inet4Address(host: String) : InetAddress(host)
class Inet6Address(host: String) : InetAddress(host)

class InetSocketAddress(val hostName: String?, val port: Int) : SocketAddress() {
    constructor(port: Int) : this("0.0.0.0", port)
    constructor(addr: InetAddress, port: Int) : this(addr.hostAddress, port)
    val address: InetAddress get() = InetAddress.getByName(hostName ?: "0.0.0.0")
    override fun toString() = "${hostName ?: "0.0.0.0"}:$port"
}

class DatagramPacket(val data: ByteArray, val length: Int = data.size, var address: InetAddress? = null, var port: Int = 0) {
    constructor(data: ByteArray, length: Int, address: InetSocketAddress) : this(data, length, address.address, address.port)
    var offset: Int = 0
    fun getData() = data
    fun getLength() = length
    fun setLength(n: Int) {}
    fun getAddress() = address
    fun getPort() = port
    fun setAddress(a: InetAddress) { address = a }
    fun setPort(p: Int) { port = p }
}

@OptIn(ExperimentalForeignApi::class)
open class DatagramSocket(port: Int = 0) : java.io.Closeable {
    protected var fd = socket(AF_INET, SOCK_DGRAM, 0)
    var soTimeout: Int = 0
        set(value) { field = value; applyTimeout() }
    var broadcast = false
    init {
        reuse()
        if (port != 0) bindPort(port)
    }
    open fun bind(addr: SocketAddress?) {
        val port = (addr as? InetSocketAddress)?.port ?: 0
        if (port != 0) bindPort(port)
    }
    fun send(packet: DatagramPacket) {
        memScoped {
            val addr = alloc<sockaddr_in>()
            fill(addr, packet.address?.hostAddress ?: "255.255.255.255", packet.port)
            packet.data.usePinnedBytes(packet.length) { ptr ->
                sendto(fd, ptr, packet.length.convert(), 0, addr.ptr.reinterpret(), sizeOf<sockaddr_in>().convert())
            }
        }
    }
    fun receive(packet: DatagramPacket) {
        memScoped {
            val addr = alloc<sockaddr_in>()
            val len = alloc<platform.posix.socklen_tVar>()
            len.value = sizeOf<sockaddr_in>().convert()
            val n = packet.data.usePinnedBytes(packet.data.size) { ptr ->
                recvfrom(fd, ptr, packet.data.size.convert(), 0, addr.ptr.reinterpret(), len.ptr)
            }
            if (n < 0) throw SocketTimeoutException("recv")
            packet.setLength(n.toInt())
            packet.address = InetAddress(ipv4(addr))
            packet.port = htonsPort(addr.sin_port)
        }
    }
    override fun close() { close(fd) }
    fun setReuseAddress(on: Boolean) { reuse() }
    var reuseAddress: Boolean = true
    val localAddress: InetAddress get() = InetAddress.getLocalHost()
    fun connect(addr: InetSocketAddress) {}
    fun connect(addr: InetAddress, port: Int) {}
    protected fun reuse() {
        memScoped {
            val on = alloc<platform.posix.int32_tVar>(); on.value = 1
            setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, on.ptr, sizeOf<platform.posix.int32_tVar>().convert())
        }
    }
    protected fun bindPort(port: Int) {
        memScoped {
            val addr = alloc<sockaddr_in>()
            fill(addr, "0.0.0.0", port)
            if (bind(fd, addr.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) != 0) throw BindException("bind $port")
        }
    }
    private fun applyTimeout() {
        if (soTimeout <= 0) return
        memScoped {
            val tv = alloc<timeval>()
            tv.tv_sec = (soTimeout / 1000).convert()
            tv.tv_usec = ((soTimeout % 1000) * 1000).convert()
            setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, tv.ptr, sizeOf<timeval>().convert())
        }
    }
}

class MulticastSocket(port: Int? = 0) : DatagramSocket(port ?: 0) {
    fun joinGroup(addr: InetAddress) {}
    fun joinGroup(addr: String) {}
    fun joinGroup(addr: SocketAddress, nif: NetworkInterface?) {}
    fun leaveGroup(addr: InetAddress) {}
    fun setTimeToLive(ttl: Int) {}
    var timeToLive: Int = 1
    var networkInterface: NetworkInterface? = null
}

open class SocketAddress
open class Socket : java.io.Closeable {
    val outputStream get() = getOutputStream()
    val inputStream get() = getInputStream()
    private var fd: Int = -1
    var soTimeout: Int = 0
    open var tcpNoDelay: Boolean = false
    val isClosed: Boolean get() = fd < 0
    val isConnected: Boolean get() = fd >= 0
    constructor()
    constructor(host: String, port: Int) { connect(InetSocketAddress(host, port)) }
    companion object {
        fun fromFd(fd: Int) = Socket().also { it.fd = fd }
    }
    fun connect(addr: InetSocketAddress, timeout: Int = 0) {
        connectPosix(addr)
    }
    fun getInputStream() = SocketInputStream(fd)
    fun getOutputStream() = SocketOutputStream(fd)
    override fun close() { if (fd >= 0) close(fd); fd = -1 }
    @OptIn(ExperimentalForeignApi::class)
    private fun connectPosix(addr: InetSocketAddress) {
        fd = socket(AF_INET, SOCK_STREAM, 0)
        memScoped {
            val sa = alloc<sockaddr_in>()
            fill(sa, addr.address.hostAddress, addr.port)
            if (connect(fd, sa.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) != 0) throw ConnectException("${addr.hostName}:${addr.port}")
        }
    }
}

class ServerSocket(port: Int = 0) : java.io.Closeable {
    @OptIn(ExperimentalForeignApi::class)
    private val fd = socket(AF_INET, SOCK_STREAM, 0)
    var soTimeout: Int = 0
    init {
        memScoped {
            val on = alloc<platform.posix.int32_tVar>(); on.value = 1
            setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, on.ptr, sizeOf<platform.posix.int32_tVar>().convert())
            val addr = alloc<sockaddr_in>()
            fill(addr, "0.0.0.0", port)
            if (bind(fd, addr.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) != 0) throw BindException("bind $port")
            listen(fd, 16)
        }
    }
    val localPort: Int = port
    var reuseAddress: Boolean = true
    val isClosed: Boolean get() = false
    fun bind(addr: SocketAddress?) {}
    @OptIn(ExperimentalForeignApi::class)
    fun accept(): Socket {
        val client = accept(fd, null, null)
        return Socket.fromFd(client)
    }
    override fun close() { close(fd) }
}

@OptIn(ExperimentalForeignApi::class)
class SocketInputStream(private val fd: Int) : java.io.InputStream() {
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) == 1) one[0].toInt() and 0xff else -1
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int = b.usePinnedBytes(len, off) { ptr ->
        val n = recv(fd, ptr, len.convert(), 0)
        if (n <= 0) -1 else n.toInt()
    }
}

@OptIn(ExperimentalForeignApi::class)
class SocketOutputStream(private val fd: Int) : java.io.OutputStream() {
    override fun write(b: Int) = write(byteArrayOf(b.toByte()))
    override fun write(b: ByteArray, off: Int, len: Int) {
        var sent = 0
        while (sent < len) {
            val n = b.usePinnedBytes(len - sent, off + sent) { ptr -> send(fd, ptr, (len - sent).convert(), 0) }
            if (n <= 0) throw SocketException("send")
            sent += n.toInt()
        }
    }
}

class DataInputStream(private val inner: java.io.InputStream) : java.io.InputStream() {
    override fun read() = inner.read()
    override fun read(b: ByteArray, off: Int, len: Int) = inner.read(b, off, len)
    fun readFully(b: ByteArray) {
        var off = 0
        while (off < b.size) {
            val n = read(b, off, b.size - off)
            if (n < 0) throw java.io.EOFException()
            off += n
        }
    }
    fun readInt(): Int {
        val b = ByteArray(4); readFully(b)
        return ((b[0].toInt() and 0xff) shl 24) or ((b[1].toInt() and 0xff) shl 16) or ((b[2].toInt() and 0xff) shl 8) or (b[3].toInt() and 0xff)
    }
    fun readUnsignedShort(): Int {
        val b = ByteArray(2); readFully(b)
        return ((b[0].toInt() and 0xff) shl 8) or (b[1].toInt() and 0xff)
    }
    override fun close() = inner.close()
}

class DataOutputStream(private val inner: java.io.OutputStream) : java.io.OutputStream() {
    override fun write(b: Int) = inner.write(b)
    override fun write(b: ByteArray, off: Int, len: Int) = inner.write(b, off, len)
    fun writeInt(v: Int) { write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())) }
    fun writeShort(v: Int) { write(byteArrayOf((v ushr 8).toByte(), v.toByte())) }
    override fun flush() = inner.flush()
    override fun close() = inner.close()
}

class NetworkInterface(val name: String, private val addrs: List<InetAddress>) {
    val inetAddresses = object : java.util.Enumeration<InetAddress> {
        private val it = addrs.iterator()
        override fun hasMoreElements() = it.hasNext()
        override fun nextElement() = it.next()
    }
    val isUp = true
    val isLoopback = name.startsWith("lo")
    val supportsMulticast = true
    val isPointToPoint = false
    val interfaceAddresses: List<InterfaceAddress> = emptyList()
    companion object {
        fun getNetworkInterfaces(): java.util.Enumeration<NetworkInterface> {
            val list = listOf(NetworkInterface("en0", listOf(InetAddress.getByName("127.0.0.1"))))
            return object : java.util.Enumeration<NetworkInterface> {
                private val it = list.iterator()
                override fun hasMoreElements() = it.hasNext()
                override fun nextElement() = it.next()
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun fill(addr: sockaddr_in, host: String, port: Int) {
    addr.sin_family = AF_INET.convert()
    addr.sin_port = htons(port)
    addr.sin_addr.s_addr = inetAddr(host)
}

internal fun htons(port: Int): UShort {
    val p = port and 0xffff
    return (((p and 0xff) shl 8) or (p shr 8)).toUShort()
}
internal fun htonsPort(value: UShort): Int {
    val p = value.toInt()
    return ((p and 0xff) shl 8) or (p shr 8)
}

@OptIn(ExperimentalForeignApi::class)
internal fun ipv4(addr: sockaddr_in): String {
    val v = addr.sin_addr.s_addr
    return "${v and 0xffu}.${(v shr 8) and 0xffu}.${(v shr 16) and 0xffu}.${(v shr 24) and 0xffu}"
}

internal fun inetAddr(host: String): UInt {
    val parts = host.split('.')
    if (parts.size != 4) return 0u
    return (parts[0].toUInt() or (parts[1].toUInt() shl 8) or (parts[2].toUInt() shl 16) or (parts[3].toUInt() shl 24))
}

@OptIn(ExperimentalForeignApi::class)
internal inline fun <R> ByteArray.usePinnedBytes(len: Int, off: Int = 0, block: (CPointer<ByteVar>) -> R): R = memScoped {
    val tmp = allocArray<ByteVar>(len)
    for (i in 0 until len) tmp[i] = this@usePinnedBytes[off + i]
    val result = block(tmp)
    if (len > 0) tmp.readBytes(len).copyInto(this@usePinnedBytes, off)
    result
}
