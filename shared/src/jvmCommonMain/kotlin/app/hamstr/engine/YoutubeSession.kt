package app.hamstr.engine

import app.hamstr.nowMs
import app.hamstr.nowNs
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Only an explicitly imported YouTube session. Never part of Prefs or Backup. */
class YoutubeSession(root: File, private val guest: () -> Boolean) {
    private val starts = Mutex()
    private var lastStart: Long? = null

    // Space out bursts from the queue and previews without holding a lock during a transfer.
    private suspend fun pace() = starts.withLock {
        lastStart?.let { delay(1000L - (nowNs() - it) / 1_000_000L) }
        lastStart = nowNs()
    }

    private val dir = File(root, "youtube-session")
    private val saved = File(dir, "cookies.txt")
    val present get() = saved.isFile
    val active get() = !guest() && present

    fun save(input: InputStream) {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val count = input.read(chunk)
            if (count < 0) break
            require(buffer.size() + count <= 2_000_000)
            buffer.write(chunk, 0, count)
        }
        val rows = buffer.toString("UTF-8").lineSequence().mapNotNull { line ->
            val row = line.removePrefix("#HttpOnly_")
            if (row.isBlank() || row.startsWith("#")) return@mapNotNull null
            val fields = row.split('\t')
            if (fields.size != 7 || fields[0].removePrefix(".").lowercase() !in
                setOf("youtube.com", "www.youtube.com", "music.youtube.com")) return@mapNotNull null
            val expiry = fields[4].ifEmpty { "0" }.toLongOrNull() ?: return@mapNotNull null
            if (expiry != 0L && expiry <= nowMs() / 1000) return@mapNotNull null
            if ((fields[1] != if (row.startsWith(".")) "TRUE" else "FALSE") ||
                fields[3] !in listOf("TRUE", "FALSE") || !fields[2].startsWith("/") ||
                fields[5].isBlank() || fields[6].isBlank()) return@mapNotNull null
            row
        }.toList()
        require(rows.any { it.split('\t')[5] in setOf("SID", "SAPISID", "__Secure-1PSID", "__Secure-3PSID", "__Secure-3PAPISID") })
        if (dir.mkdirs()) {
            dir.setReadable(false, false)
            dir.setExecutable(false, false)
            dir.setReadable(true, true)
            dir.setExecutable(true, true)
        }
        val tmp = Files.createTempFile(dir.toPath(), "import", ".tmp").toFile()
        try {
            tmp.printWriter().use { out ->
                out.println("# Netscape HTTP Cookie File")
                rows.forEach(out::println)
                check(!out.checkError())
            }
            Files.move(tmp.toPath(), saved.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            tmp.delete()
        }
    }

    fun remove() { Files.deleteIfExists(saved.toPath()) }

    // yt-dlp writes back to its cookie jar. Give concurrent jobs separate disposable copies.
    suspend fun <T> useFor(url: String, run: suspend (File?) -> T): T {
        if (!isYoutube(url)) return run(null)
        pace()
        if (!active) return run(null)
        val copy = Files.createTempFile(dir.toPath(), "job", ".txt").toFile()
        try {
            saved.inputStream().use { src -> copy.outputStream().use { src.copyTo(it) } }
            return run(copy)
        } finally {
            copy.delete()
        }
    }

    companion object {
        fun options(url: String, jar: File?): List<String> = when {
            !isYoutube(url) -> emptyList()
            jar == null -> listOf("--ignore-config", "--no-cookies", "--no-cookies-from-browser")
            else -> listOf("--ignore-config", "--cookies", jar.path)
        }

        fun isYoutube(url: String): Boolean {
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            if (uri.scheme?.lowercase() !in listOf("http", "https")) return false
            val host = uri.host?.lowercase() ?: return false
            return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com")
        }
    }
}
