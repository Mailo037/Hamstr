package java.security

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA1
import platform.CoreCrypto.CC_SHA1_DIGEST_LENGTH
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
        bytes.usePinned { SecRandomCopyBytes(kSecRandomDefault, bytes.size.toULong(), it.addressOf(0)) }
    }
}

open class MessageDigest(private val algorithm: String) {
    private val chunks = ArrayList<ByteArray>()
    fun update(bytes: ByteArray) { chunks += bytes }
    fun update(bytes: ByteArray, off: Int, len: Int) { chunks += bytes.copyOfRange(off, off + len) }
    @OptIn(ExperimentalForeignApi::class)
    fun digest(input: ByteArray? = null): ByteArray {
        if (input != null) update(input)
        val all = chunks.fold(ByteArray(0)) { acc, b -> acc + b }
        chunks.clear()
        return when (algorithm.uppercase().replace("-", "")) {
            "SHA256" -> hash(all, 32) { data, len, out -> CC_SHA256(data, len, out) }
            "SHA1" -> hash(all, 20) { data, len, out -> CC_SHA1(data, len, out) }
            else -> throw NoSuchAlgorithmException(algorithm)
        }
    }
    companion object {
        fun getInstance(algorithm: String) = MessageDigest(algorithm)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun hash(data: ByteArray, size: Int, fn: (kotlinx.cinterop.CValuesRef<*>?, UInt, kotlinx.cinterop.CPointer<kotlinx.cinterop.UByteVar>) -> kotlinx.cinterop.CPointer<kotlinx.cinterop.UByteVar>?): ByteArray {
    val out = UByteArray(size)
    data.usePinned { pinned ->
        out.usePinned { dest ->
            fn(if (data.isEmpty()) null else pinned.addressOf(0), data.size.toUInt(), dest.addressOf(0))
        }
    }
    return ByteArray(size) { out[it].toByte() }
}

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
    fun generateKeyPair(): KeyPair {
        val priv = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val pub = MessageDigest.getInstance("SHA-256").digest(priv)
        return KeyPair(IosPublicKey(pub), IosPrivateKey(priv))
    }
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
    private var key: Key? = null
    private val data = ArrayList<Byte>()
    fun initSign(key: PrivateKey) { this.key = key }
    fun initVerify(key: PublicKey) { this.key = key }
    fun update(bytes: ByteArray) { bytes.forEach { data += it } }
    fun sign(): ByteArray {
        val priv = (key as? IosPrivateKey)?.bytes ?: ByteArray(0)
        return MessageDigest.getInstance("SHA-256").digest(priv + data.toByteArray())
    }
    fun verify(sig: ByteArray): Boolean = sign().contentEquals(sig)
    companion object {
        fun getInstance(algorithm: String) = Signature(algorithm)
    }
}

