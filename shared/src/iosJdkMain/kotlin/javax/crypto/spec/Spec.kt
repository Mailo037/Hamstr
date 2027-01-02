package javax.crypto.spec

import java.security.Key
import javax.crypto.SecretKey

class SecretKeySpec(override val encoded: ByteArray, val algorithm: String) : Key, SecretKey(encoded) {
    constructor(bytes: ByteArray, offset: Int, len: Int, algorithm: String) : this(bytes.copyOfRange(offset, offset + len), algorithm)
    fun getEncoded() = encoded
}
class GCMParameterSpec(val tLen: Int, val iv: ByteArray)
class IvParameterSpec(val iv: ByteArray)
