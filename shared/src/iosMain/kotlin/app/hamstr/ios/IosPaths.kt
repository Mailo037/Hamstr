package app.hamstr.ios

import app.hamstr.data.KeyValues
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import java.io.File

object IosPaths {
    private fun folder(kind: ULong): File =
        File(NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String).also { it.mkdirs() }

    /** What the Files app shows as On My iPhone › Hamstr. */
    val documents: File by lazy { folder(NSDocumentDirectory) }
    val downloads: File get() = File(documents, "Hamstr").also { it.mkdirs() }

    /** Hamstr's own files, away from the downloads, where nobody deletes the history by accident. */
    val data: File get() = File(folder(NSApplicationSupportDirectory), "Hamstr").also { it.mkdirs() }
    val parts: File get() = File(data, "parts").also { it.mkdirs() }
    val cache: File get() = File(folder(NSCachesDirectory), "Hamstr").also { it.mkdirs() }

    /** The app itself, and in it what yt-dlp runs on. */
    val bundle: File get() = File(NSBundle.mainBundle.bundlePath)
    val engine: List<File> get() = listOf(File(bundle, "python"), File(bundle, "yt_dlp_root"), File(bundle, "Frameworks"))
}

class IosKeyValues(private val name: String) : KeyValues {
    private val defaults = NSUserDefaults.standardUserDefaults
    private fun key(k: String) = "$name.$k"

    override fun getString(key: String, default: String?) = defaults.stringForKey(key(key)) ?: default
    override fun getInt(key: String, default: Int) = if (defaults.objectForKey(key(key)) == null) default else defaults.integerForKey(key(key)).toInt()
    override fun getLong(key: String, default: Long) = defaults.stringForKey(key(key))?.toLongOrNull() ?: default
    override fun getBoolean(key: String, default: Boolean) = if (defaults.objectForKey(key(key)) == null) default else defaults.boolForKey(key(key))
    override fun all(): Map<String, Any?> {
        val prefix = "$name."
        return defaults.dictionaryRepresentation().mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            if (!key.startsWith(prefix)) null else key.removePrefix(prefix) to v
        }.toMap()
    }
    override fun edit(): KeyValues.Editor = object : KeyValues.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value.toString() }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun apply() {
            changes.forEach { (k, v) ->
                if (v == null) defaults.removeObjectForKey(key(k))
                else when (v) {
                    is Boolean -> defaults.setBool(v, key(k))
                    is Int -> defaults.setInteger(v.toLong(), key(k))
                    else -> defaults.setObject(v.toString(), key(k))
                }
            }
        }
    }
}

fun folderSize(dir: File): Long = if (!dir.exists()) 0 else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
