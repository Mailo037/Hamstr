package javax.crypto

import java.security.noCrypto

// Refuses, see noCrypto: nothing may pass for sealed that isn't.

open class SecretKey(open val encoded: ByteArray)

class Mac(private val algorithm: String) {
    fun init(key: java.security.Key) { noCrypto(algorithm) }
    fun update(bytes: ByteArray) { noCrypto(algorithm) }
    fun update(b: Byte) { noCrypto(algorithm) }
    fun doFinal(bytes: ByteArray? = null): ByteArray = noCrypto(algorithm)
    companion object {
        fun getInstance(algorithm: String) = Mac(algorithm)
    }
}

class Cipher(private val transformation: String) {
    fun init(mode: Int, key: java.security.Key, spec: Any? = null) { noCrypto(transformation) }
    fun updateAAD(aad: ByteArray) { noCrypto(transformation) }
    fun doFinal(input: ByteArray, offset: Int, len: Int): ByteArray = noCrypto(transformation)
    fun doFinal(input: ByteArray): ByteArray = noCrypto(transformation)
    companion object {
        const val ENCRYPT_MODE = 1
        const val DECRYPT_MODE = 2
        fun getInstance(transformation: String) = Cipher(transformation)
    }
}

class KeyAgreement(private val algorithm: String) {
    fun init(key: java.security.Key) { noCrypto(algorithm) }
    fun doPhase(key: java.security.Key, last: Boolean) { noCrypto(algorithm) }
    fun generateSecret(): ByteArray = noCrypto(algorithm)
    companion object {
        fun getInstance(algorithm: String) = KeyAgreement(algorithm)
    }
}
