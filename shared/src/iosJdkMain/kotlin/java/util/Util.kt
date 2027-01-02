package java.util

import kotlin.random.Random
import platform.Foundation.NSDate
import platform.Foundation.NSLocale
import platform.Foundation.NSUUID
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.localeIdentifier
import platform.Foundation.timeIntervalSince1970

class UUID private constructor(private val value: String) {
    override fun toString() = value
    override fun equals(other: Any?) = other is UUID && other.value == value
    override fun hashCode() = value.hashCode()
    companion object {
        fun randomUUID() = UUID(NSUUID().UUIDString.lowercase())
        fun fromString(text: String) = UUID(text.lowercase())
    }
}

class Locale(val language: String, val country: String = "") {
    companion object {
        val ROOT = Locale("")
        val US = Locale("en", "US")
        fun forLanguageTag(tag: String): Locale {
            val parts = tag.replace('_', '-').split('-')
            return Locale(parts[0], parts.getOrNull(1) ?: "")
        }
        fun getDefault(): Locale {
            val id = NSLocale.currentLocale.localeIdentifier.replace('_', '-')
            val lang = NSLocale.currentLocale.languageCode ?: id.substringBefore('-')
            val country = id.substringAfter('-', "")
            return Locale(lang, country)
        }
    }
    override fun toString() = if (country.isEmpty()) language else "$language-$country"
}

class Date(val time: Long = (platform.Foundation.NSDate().timeIntervalSince1970 * 1000.0).toLong()) {
    override fun toString() = time.toString()
}

class Calendar private constructor() {
    // Like Java's; the device's own may count its years differently (Japanese, Buddhist).
    private val gregorian = platform.Foundation.NSCalendar.calendarWithIdentifier(platform.Foundation.NSCalendarIdentifierGregorian)
        ?: platform.Foundation.NSCalendar.currentCalendar
    var timeInMillis: Long = (platform.Foundation.NSDate().timeIntervalSince1970 * 1000.0).toLong()
    fun get(field: Int): Int {
        val date = NSDate(timeInMillis / 1000.0)
        val cal = gregorian
        val comps = cal.components(
            platform.Foundation.NSCalendarUnitYear or platform.Foundation.NSCalendarUnitMonth or
                platform.Foundation.NSCalendarUnitDay or platform.Foundation.NSCalendarUnitHour or
                platform.Foundation.NSCalendarUnitMinute or platform.Foundation.NSCalendarUnitSecond,
            date,
        )
        return when (field) {
            YEAR -> comps.year.toInt()
            MONTH -> comps.month.toInt() - 1
            DAY_OF_MONTH -> comps.day.toInt()
            HOUR_OF_DAY -> comps.hour.toInt()
            MINUTE -> comps.minute.toInt()
            SECOND -> comps.second.toInt()
            else -> 0
        }
    }
    fun add(field: Int, amount: Int) { set(field, get(field) + amount) }
    fun set(field: Int, value: Int) {
        // Enough for Schedule: rebuild from current fields.
        val y = if (field == YEAR) value else get(YEAR)
        val m = if (field == MONTH) value else get(MONTH)
        val d = if (field == DAY_OF_MONTH) value else get(DAY_OF_MONTH)
        val h = if (field == HOUR_OF_DAY) value else get(HOUR_OF_DAY)
        val min = if (field == MINUTE) value else get(MINUTE)
        val s = if (field == SECOND) value else get(SECOND)
        val comps = platform.Foundation.NSDateComponents().apply {
            year = y.toLong(); month = (m + 1).toLong(); day = d.toLong()
            hour = h.toLong(); minute = min.toLong(); second = s.toLong()
        }
        timeInMillis = ((gregorian.dateFromComponents(comps)?.timeIntervalSince1970 ?: 0.0) * 1000).toLong()
    }
    fun set(year: Int, month: Int, day: Int, hour: Int, minute: Int) {
        set(YEAR, year); set(MONTH, month); set(DAY_OF_MONTH, day); set(HOUR_OF_DAY, hour); set(MINUTE, minute); set(SECOND, 0)
    }
    val time: Date get() = Date(timeInMillis)
    companion object {
        const val YEAR = 1
        const val MONTH = 2
        const val DAY_OF_MONTH = 5
        const val HOUR_OF_DAY = 11
        const val MINUTE = 12
        const val SECOND = 13
        const val MILLISECOND = 14
        fun getInstance() = Calendar()
    }
}

class Properties {
    private val map = LinkedHashMap<String, String>()
    fun putAll(from: Map<String, String>) { map.putAll(from) }
    fun getProperty(key: String) = map[key]
    fun stringPropertyNames() = map.keys
    fun store(out: java.io.OutputStream, comment: String?) {
        val text = buildString {
            if (comment != null) append("# ").append(comment).append('\n')
            for ((k, v) in map) append(k).append('=').append(v.replace("\n", "\\n")).append('\n')
        }
        out.write(text.encodeToByteArray())
    }
    fun load(input: java.io.InputStream) {
        input.readBytes().decodeToString().lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) return@forEach
            val i = trimmed.indexOf('=')
            if (i > 0) map[trimmed.substring(0, i)] = trimmed.substring(i + 1).replace("\\n", "\n")
        }
    }
}

class Base64 private constructor() {
    companion object {
        fun getEncoder() = Encoder
        fun getDecoder() = Decoder
        fun getUrlEncoder() = Encoder
        fun getUrlDecoder() = Decoder
    }
    object Encoder {
        fun encodeToString(bytes: ByteArray) = kotlin.io.encoding.Base64.encode(bytes)
        fun encode(bytes: ByteArray) = encodeToString(bytes).encodeToByteArray()
        fun withoutPadding() = this
    }
    object Decoder {
        fun decode(text: String) = kotlin.io.encoding.Base64.decode(text)
        fun decode(bytes: ByteArray) = decode(bytes.decodeToString())
    }
}

// java.util.Base64 is referenced as java.util.Base64; keep a nested alias.
@Suppress("unused")
private val keep = Random
