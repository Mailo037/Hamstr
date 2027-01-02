package java.nio.charset

class Charset(val name: String) {
    override fun toString() = name
}

object Charsets {
    val UTF_8 = Charset("UTF-8")
    val ISO_8859_1 = Charset("ISO-8859-1")
    val US_ASCII = Charset("US-ASCII")
}

object StandardCharsets {
    val UTF_8 = Charsets.UTF_8
    val ISO_8859_1 = Charsets.ISO_8859_1
    val US_ASCII = Charsets.US_ASCII
}

fun ByteArray.decode(charset: Charset = Charsets.UTF_8) = decodeToString()
fun String.encode(charset: Charset = Charsets.UTF_8) = encodeToByteArray()
