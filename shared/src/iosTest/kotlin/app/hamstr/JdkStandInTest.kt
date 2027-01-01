package app.hamstr

import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.json.JSONArray
import org.json.JSONObject

/** The JDK stand-in does what the shared code expects of the real one. */
class JdkStandInTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { hamstrFormat("%02x", it) }

    @Test
    fun formats() {
        assertEquals("1:05 %", hamstrFormat("%d:%02d %%", 1, 5))
        assertEquals("83.250000", rootFormat("%.6f", 83.25))
        assertEquals("12345678.9", hamstrFormat("%.1f", 12_345_678.9))
        assertEquals("-0.5", hamstrFormat("%.1f", -0.5))
        assertEquals("ff007f", hex(byteArrayOf(-1, 0, 127)))
    }

    @Test
    fun hashes() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex(MessageDigest.getInstance("SHA-256").digest("abc".encodeToByteArray())))
        val parts = MessageDigest.getInstance("SHA-1")
        parts.update("a".encodeToByteArray())
        parts.update("xbcx".encodeToByteArray(), 1, 2)
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", hex(parts.digest()))
    }

    @Test
    fun mapsShowTheirViews() {
        val map = ConcurrentHashMap<String, Int>()
        map["a"] = 1; map["b"] = 2; map["c"] = 3
        map.keys.remove("a")
        map.entries.removeAll { it.value == 2 }
        assertEquals(setOf("c"), map.keys.toSet())
        val set = ConcurrentHashMap.newKeySet<String>()
        assertTrue(set.add("x"))
        assertFalse(set.add("x"))
        set.clear()
        assertTrue(set.isEmpty())
    }

    @Test
    fun askingAQueueTakesNothing() {
        val queue = LinkedBlockingQueue<Int>()
        assertTrue(queue.isEmpty())
        queue.put(1)
        assertFalse(queue.isEmpty())
        assertEquals(1, queue.poll())
    }

    @Test
    fun urls() {
        assertEquals("a+b%26%C3%BC*", URLEncoder.encode("a b&ü*", "UTF-8"))
        assertEquals("a b&ü+", URLDecoder.decode("a+b%26%C3%BC%2B", "UTF-8"))
    }

    @Test
    fun readsLettersAcrossBuffers() {
        val text = "x" + "ü€😀".repeat(5000)
        assertEquals(text, ByteArrayInputStream(text.encodeToByteArray()).bufferedReader().readText())
    }

    @Test
    fun json() {
        val o = JSONObject("""{"a":"","n":null,"d":1.5,"big":12345678901,"l":["ü\n"]}""")
        assertEquals("", o.getString("a"))
        assertTrue(o.isNull("n"))
        assertEquals("", o.optString("n"))
        assertTrue("\"n\":null" in o.toString())
        assertEquals(1.5, o.optDouble("d"))
        assertEquals(12_345_678_901, o.optLong("big"))
        assertEquals("ü\n", o.getJSONArray("l").getString(0))
        o.put("d", null as Any?)
        assertFalse(o.has("d"))
        assertEquals("[1,2]", JSONArray(listOf(1, 2)).toString())
    }

    @Test
    fun files() {
        val dir = File(File.createTempFile("hamstr", ".tmp").path + ".d").also { it.mkdirs() }
        val a = File(dir, "a").also { it.writeText("ä") }
        val b = File(dir, "b").also { it.writeText("old") }
        assertEquals(2, a.length())
        assertTrue(a.renameTo(b))
        assertEquals("ä", b.readText())
        // Only an empty folder goes.
        assertFalse(dir.delete())
        assertTrue(b.exists())
        assertTrue(dir.deleteRecursively())
        assertFalse(dir.exists())
    }

    @Test
    fun locksAreReentrantAndKeepTheirObject() {
        val list = ArrayList<Int>()
        val n = locked(list) { list += 1; locked(list) { list += 2; list.size } }
        assertEquals(2, n)
    }
}
