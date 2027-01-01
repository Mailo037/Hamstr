package java.security.spec

class ECGenParameterSpec(val name: String) : AlgorithmParameterSpec
interface AlgorithmParameterSpec
class X509EncodedKeySpec(val encoded: ByteArray)
class PKCS8EncodedKeySpec(val encoded: ByteArray)
