package app.hamstr.desktop

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI

/** Only the extension can send these requests from a browser. Local programs are trusted. */
internal object ChromeBridge {
    // Derived from the public key in chrome/manifest.json, stable for unpacked installs.
    const val ORIGIN = "chrome-extension://gpgbbinomhlodadhdmccckjcidnhghfn"
    private const val LIMIT = 16384

    fun start(port: Int = 47614, stash: (String) -> Unit): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 8)
        server.createContext("/") { exchange ->
            exchange.use {
                val status = runCatching { handle(it, stash) }.getOrDefault(500)
                it.sendResponseHeaders(status, -1)
            }
        }
        // HttpServer inherits the launching thread's daemon flag.
        Thread({ server.start() }, "hamstr-chrome").apply { isDaemon = true }.start()
        return server
    }

    private fun handle(request: HttpExchange, stash: (String) -> Unit): Int {
        val headers = request.requestHeaders
        if (headers.getFirst("Origin") != ORIGIN ||
            headers.getFirst("Host") != "127.0.0.1:${request.localAddress.port}") return 403
        if (request.requestMethod != "POST" || headers.getFirst("X-Hamstr") != "1") return 403
        request.responseHeaders.set("X-Hamstr", "1")
        if (request.requestURI.rawPath == "/ping") return 204
        if (request.requestURI.rawPath != "/download") return 404
        val size = headers.getFirst("Content-Length")?.toIntOrNull() ?: return 400
        if (size !in 1..LIMIT) return 413
        val bytes = request.requestBody.readNBytes(size)
        if (bytes.size != size) return 400
        // Browsers leave characters in a query that java.net.URI, here and in the engine, rejects.
        val sent = bytes.decodeToString()
        val url = if (runCatching { URI(sent) }.isSuccess) sent else
            sent.replace(Regex("[|{}^`\\[\\]\\\\\"<>]")) { "%%%02X".format(it.value[0].code) }
        val uri = runCatching { URI(url) }.getOrNull() ?: return 400
        if (uri.scheme !in listOf("https", "http") || uri.host == null || uri.userInfo != null) return 400
        stash(url)
        return 204
    }
}
