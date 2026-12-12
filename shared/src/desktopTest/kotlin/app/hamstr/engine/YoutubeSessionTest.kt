package app.hamstr.engine

import app.hamstr.res.*
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class YoutubeSessionTest {
    @Test fun loginHelpIsSpecificToYoutube() {
        val message = "[youtube] LCIVsgL0hL0: Sign in to confirm you’re not a bot. Use --cookies"
        assertEquals(Res.string.youtube_login_hint, Failures.explain(message).hint)
        assertEquals(Res.string.err_login_hint, Failures.explain("Login required").hint)
    }

    @Test fun guestModeIgnoresSavedSessionAndBrowserConfig() = runBlocking {
        val root = Files.createTempDirectory("guest-test").toFile()
        val url = "https://music.youtube.com/watch?v=abc"
        try {
            var guest = app.hamstr.data.Settings().youtubeGuest
            assertTrue(guest)
            val session = YoutubeSession(root) { guest }
            session.save(".youtube.com\tTRUE\t/\tTRUE\t0\tSID\tfixture".byteInputStream())
            assertTrue(session.present)
            assertFalse(session.active)
            session.useFor(url) {
                assertNull(it)
                assertEquals(listOf("--ignore-config", "--no-cookies", "--no-cookies-from-browser"),
                    YoutubeSession.options(url, it))
            }
            guest = false
            assertTrue(session.active)
            session.useFor(url) {
                assertNotNull(it)
                assertEquals(listOf("--ignore-config", "--cookies", it.path), YoutubeSession.options(url, it))
                assertTrue(YoutubeSession.options("https://example.org", it).isEmpty())
            }
        } finally {
            root.deleteRecursively()
        }
        Unit
    }

    @Test fun importScopeAndCleanup() = runBlocking {
        val root = Files.createTempDirectory("session-test").toFile()
        val url = "https://youtu.be/LCIVsgL0hL0"
        try {
            val session = YoutubeSession(root) { false }
            val row = ".youtube.com\tTRUE\t/\tTRUE\t0\tSID\tfixture"
            session.useFor(url) { assertNull(it) }
            session.save(("#HttpOnly_$row\n" + row.replace("youtube.com", "example.org")).byteInputStream())
            assertFails { session.save(row.replace("\t0\t", "\t123\t").byteInputStream()) }
            assertFails { session.save(row.replace("SID", "PREF").byteInputStream()) }
            session.useFor("https://youtube.com.example.org") { assertNull(it) }
            session.useFor("https://youtube.com@example.org") { assertNull(it) }
            val reopened = YoutubeSession(root) { false }
            val temp = reopened.useFor(url) { jar ->
                assertNotNull(jar)
                assertEquals(listOf("# Netscape HTTP Cookie File", row), jar.readLines())
                jar.writeText("modified")
                reopened.useFor(url) { assertEquals(row, it!!.readLines().last()) }
                jar
            }
            assertFalse(temp.exists())
            assertFails { session.useFor<Unit>(url) { error("failed") } }
            session.remove()
            assertFalse(reopened.present)
            assertFalse(root.walk().any { it.isFile })
        } finally {
            root.deleteRecursively()
        }
        Unit
    }
}
