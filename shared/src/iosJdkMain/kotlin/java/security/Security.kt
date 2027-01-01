package java.security

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA1_CTX
import platform.CoreCrypto.CC_SHA1_Final
import platform.CoreCrypto.CC_SHA1_Init
import platform.CoreCrypto.CC_SHA1_Update
import platform.CoreCrypto.CC_SHA256_CTX
import platform.CoreCrypto.CC_SHA256_Final
import platform.CoreCrypto.CC_SHA256_Init
import platform.CoreCrypto.CC_SHA256_Update
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault

open class GeneralSecurityException(message: String? = null) : Exception(message)
class NoSuchAlgorithmException(message: String? = null) : GeneralSecurityException(message)
class InvalidKeyException(message: String? = null) : GeneralSecurityException(message)
class SignatureException(message: String? = null) : GeneralSecurityException(message)

class SecureRandom {
    @OptIn(ExperimentalForeignApi::class)
    fun nextBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val status = bytes.usePinned { SecRandomCopyBytes(kSecRandomDefault, bytes.size.toULong(), it.addressOf(0)) }
        if (status != 0) throw GeneralSecurityException("No random bytes: $status")
    }
}

/** SHA-256 and SHA-1, hashed as the data comes in: a film doesn't fit into memory. */
@OptIn(ExperimentalForeignApi::class)
class MessageDigest private constructor(private val sha1: Boolean) {
    private val state = LongArray((maxOf(sizeOf<CC_SHA256_CTX>(), sizeOf<CC_SHA1_CTX>()) / 8 + 1).toInt())

    init { reset() }

    fun reset() {
        state.usePinned {
            val s = it.addressOf(0)
            if (sha1) CC_SHA1_Init(s.reinterpret()) else CC_SHA256_Init(s.reinterpret())
        }
    }
    fun update(bytes: ByteArray) = update(bytes, 0, bytes.size)
    fun update(bytes: ByteArray, off: Int, len: Int) {
        if (len == 0) return
        state.usePinned { st ->
            bytes.usePinned { data ->
                val s = st.addressOf(0)
                if (sha1) CC_SHA1_Update(s.reinterpret(), data.addressOf(off), len.toUInt())
                else CC_SHA256_Update(s.reinterpret(), data.addressOf(off), len.toUInt())
            }
        }
    }
    fun digest(input: ByteArray? = null): ByteArray {
        if (input != null) update(input)
        val out = UByteArray(if (sha1) 20 else 32)
        state.usePinned { st ->
            out.usePinned { dest ->
                val s = st.addressOf(0)
                if (sha1) CC_SHA1_Final(dest.addressOf(0), s.reinterpret()) else CC_SHA256_Final(dest.addressOf(0), s.reinterpret())
            }
        }
        reset()
        return out.toByteArray()
    }
    companion object {
        fun getInstance(algorithm: String) = when (algorithm.uppercase().replace("-", "")) {
            "SHA256" -> MessageDigest(sha1 = false)
            "SHA1" -> MessageDigest(sha1 = true)
            else -> throw NoSuchAlgorithmException(algorithm)
        }
    }
}

/**
 * Keys, signatures and encryption aren't there on iOS yet, so everything that needs them refuses.
 * A stand-in that only looks like them would be worse than none: it would take anyone's signature.
 */
internal fun noCrypto(what: String): Nothing = throw NoSuchAlgorithmException("$what isn't there on iOS yet")

interface Key
interface PublicKey : Key { val encoded: ByteArray get() = ByteArray(0) }
interface PrivateKey : Key { val encoded: ByteArray get() = ByteArray(0) }
class KeyPair(val public: PublicKey, val private: PrivateKey) {
    fun getPublic() = public
    fun getPrivate() = private
}

class IosPublicKey(val bytes: ByteArray) : PublicKey { override val encoded get() = bytes }
class IosPrivateKey(val bytes: ByteArray) : PrivateKey { override val encoded get() = bytes }

class KeyPairGenerator(private val algorithm: String) {
    fun initialize(spec: Any?) {}
    fun generateKeyPair(): KeyPair = noCrypto(algorithm)
    companion object {
        fun getInstance(algorithm: String) = KeyPairGenerator(algorithm)
    }
}

class KeyFactory(private val algorithm: String) {
    fun generatePublic(spec: java.security.spec.X509EncodedKeySpec) = IosPublicKey(spec.encoded)
    fun generatePrivate(spec: java.security.spec.PKCS8EncodedKeySpec) = IosPrivateKey(spec.encoded)
    companion object {
        fun getInstance(algorithm: String) = KeyFactory(algorithm)
    }
}

class Signature(private val algorithm: String) {
    fun initSign(key: PrivateKey) { noCrypto(algorithm) }
    fun initVerify(key: PublicKey) { noCrypto(algorithm) }
    fun update(bytes: ByteArray) { noCrypto(algorithm) }
    fun sign(): ByteArray = noCrypto(algorithm)
    fun verify(sig: ByteArray): Boolean = noCrypto(algorithm)
    companion object {
        fun getInstance(algorithm: String) = Signature(algorithm)
    }
}
