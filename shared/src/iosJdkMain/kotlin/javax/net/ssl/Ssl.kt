package javax.net.ssl

import java.net.Socket
import java.security.cert.X509Certificate

// No TLS behind these yet: they fail instead of sending in the clear what should be encrypted.
private fun noTls(): Nothing = throw java.io.IOException("TLS sockets aren't there on iOS yet")

class SSLSocket : Socket() {
    fun startHandshake() { noTls() }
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
    fun createSocket(host: String, port: Int): SSLSocket = noTls()
    fun createSocket(): SSLSocket = noTls()
}
interface TrustManager
interface X509TrustManager : TrustManager {
    fun checkClientTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?)
    fun checkServerTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?)
    fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate>
}
