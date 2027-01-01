package javax.net.ssl

import java.net.Socket
import java.security.cert.X509Certificate

class SSLSocket : Socket() {
    fun startHandshake() {}
}
class SSLContext(private val protocol: String) {
    fun init(km: Any?, tm: Array<TrustManager>?, random: Any?) {}
    fun getSocketFactory() = SSLSocketFactory()
    val socketFactory get() = getSocketFactory()
    companion object {
        fun getInstance(protocol: String) = SSLContext(protocol)
    }
}
class SSLSocketFactory {
    fun createSocket(host: String, port: Int) = SSLSocket().also { it.connect(java.net.InetSocketAddress(host, port)) }
    fun createSocket() = SSLSocket()
}
interface TrustManager
interface X509TrustManager : TrustManager {
    fun checkClientTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?)
    fun checkServerTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?)
    fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate>
}
