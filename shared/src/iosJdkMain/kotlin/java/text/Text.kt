package java.text

import java.util.Date
import java.util.Locale
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale

open class DateFormat {
    open fun format(date: Date): String = date.time.toString()
    companion object {
        const val SHORT = 3
        const val MEDIUM = 2
        fun getTimeInstance(style: Int, locale: Locale = Locale.getDefault()): DateFormat = SimpleDateFormat(if (style == SHORT) "HH:mm" else "HH:mm:ss", locale)
        fun getDateInstance(style: Int, locale: Locale = Locale.getDefault()): DateFormat = SimpleDateFormat("yyyy-MM-dd", locale)
    }
}

class SimpleDateFormat(private val pattern: String, private val locale: Locale = Locale.getDefault()) : DateFormat() {
    override fun format(date: Date): String {
        val fmt = NSDateFormatter()
        fmt.dateFormat = pattern.replace("yyyy", "yyyy").replace("dd", "dd")
        fmt.locale = NSLocale(locale.toString().ifEmpty { "en_US_POSIX" })
        return fmt.stringFromDate(NSDate(date.time / 1000.0))
    }
}
