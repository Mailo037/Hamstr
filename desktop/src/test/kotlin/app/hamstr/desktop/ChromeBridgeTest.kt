package app.hamstr.desktop

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals

class ChromeBridgeTest {
    @Test fun onlyAcceptsExtensionPostsWithWebLinks() {
        val links = ConcurrentLinkedQueue<String>()
        val server = ChromeBridge.start(0) { links.add(it) }
        val client = HttpClient.newHttpClient()
        fun post(url: String, origin: String = ChromeBridge.ORIGIN, path: String = "download", header: Boolean = true): Int {
            val request = HttpRequest.newBuilder(URI("http://127.0.0.1:${server.address.port}/$path"))
                .header("Origin", origin).POST(HttpRequest.BodyPublishers.ofString(url))
            if (header) request.header("X-Hamstr", "1")
            return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode()
        }
        try {
            val link = "https://example.org/watch?v=abc&list=1"
            assertEquals(204, post("", path = "ping"))
            assertEquals(403, post(link, "https://example.org"))
            assertEquals(403, post(link, header = false))
            assertEquals(404, post(link, path = "other"))
            assertEquals(413, post(link + "a".repeat(16384)))
            for (bad in listOf("file:///secret", "http://user@host/", "blob:https://example.org/", "$link\n$link"))
                assertEquals(400, post(bad))
            assertEquals(204, post(link))
            assertEquals(204, post("https://example.org/a?x=1|2&y[]={z}"))
            assertEquals(listOf(link, "https://example.org/a?x=1%7C2&y%5B%5D=%7Bz%7D"), links.toList())
        } finally {
            server.stop(0)
        }
    }
}
