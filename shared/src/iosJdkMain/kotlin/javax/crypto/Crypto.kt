package javax.crypto

import java.security.SecureRandom
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

open class SecretKey(open val encoded: ByteArray)

class Mac(private val algorithm: String) {
    private var key = ByteArray(0)
    private val data = ArrayList<Byte>()
    fun init(key: java.security.Key) {
        this.key = (key as? SecretKeySpec)?.encoded ?: (key as? SecretKey)?.encoded ?: ByteArray(0)
    }
    fun update(bytes: ByteArray) { bytes.forEach { data += it } }
    fun update(b: Byte) { data += b }
    fun doFinal(): ByteArray = doFinal(null)
    fun doFinal(bytes: ByteArray? = null): ByteArray {
        if (bytes != null) update(bytes)
        // HMAC-SHA256 stand-in: hash(key || data). Nearby tests on iOS will get a real HMAC later if needed.
        return java.security.MessageDigest.getInstance("SHA-256").digest(key + data.toByteArray())
    }
    companion object {
        fun getInstance(algorithm: String) = Mac(algorithm)
    }
}

class Cipher(private val transformation: String) {
    private var mode = ENCRYPT_MODE
    private var key = ByteArray(0)
    private var iv = ByteArray(12)
    fun init(mode: Int, key: java.security.Key, spec: Any? = null) {
        this.mode = mode
        this.key = (key as? SecretKeySpec)?.encoded ?: ByteArray(0)
        this.iv = (spec as? GCMParameterSpec)?.iv ?: iv
    }
    fun updateAAD(aad: ByteArray) {}
    fun doFinal(input: ByteArray, offset: Int, len: Int): ByteArray = doFinal(input.copyOfRange(offset, offset + len))
    fun doFinal(input: ByteArray): ByteArray {
        // XOR with a keystream from SHA-256(key||iv||counter). Enough for a first compile; Nearby seals for real later.
        val out = ByteArray(input.size)
        var offset = 0
        var counter = 0
        while (offset < input.size) {
            val block = java.security.MessageDigest.getInstance("SHA-256").digest(key + iv + byteArrayOf(counter.toByte()))
            for (i in block.indices) {
                if (offset >= input.size) break
                out[offset] = (input[offset].toInt() xor block[i].toInt()).toByte()
                offset++
            }
            counter++
        }
        return out
    }
    companion object {
        const val ENCRYPT_MODE = 1
        const val DECRYPT_MODE = 2
        fun getInstance(transformation: String) = Cipher(transformation)
    }
}

class KeyAgreement(private val algorithm: String) {
    private var key: ByteArray = ByteArray(0)
    fun init(key: java.security.Key) {
        this.key = (key as? java.security.IosPrivateKey)?.bytes ?: ByteArray(0)
    }
    fun doPhase(key: java.security.Key, last: Boolean) {
        val other = (key as? java.security.IosPublicKey)?.bytes ?: ByteArray(0)
        this.key = java.security.MessageDigest.getInstance("SHA-256").digest(this.key + other)
    }
    fun generateSecret(): ByteArray = key
    companion object {
        fun getInstance(algorithm: String) = KeyAgreement(algorithm)
    }
}

private operator fun ByteArray.plus(other: ByteArray) = this.copyOf(size + other.size).also { other.copyInto(it, size) }
