package app.hamstr

import platform.Foundation.NSDate
import platform.Foundation.NSProcessInfo
import platform.Foundation.timeIntervalSince1970
import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.CLOCK_MONOTONIC
import platform.posix.clock_gettime_nsec_np

actual fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

@OptIn(ExperimentalForeignApi::class)
actual fun nowNs(): Long = clock_gettime_nsec_np(CLOCK_MONOTONIC.toUInt()).toLong()

actual fun sysProp(key: String): String? = when (key) {
    "os.name" -> "iOS"
    "hamstr.version" -> NSProcessInfo.processInfo.environment["HAMSTR_VERSION"] as? String
    "hamstr.cheekVersion" -> NSProcessInfo.processInfo.environment["HAMSTR_CHEEK_VERSION"] as? String
    else -> null
}

actual fun hamstrFormat(pattern: String, vararg args: Any?): String {
    // Enough of printf for Hamstr's own patterns: %s %d %02d %.0f %.1f %% and plain text.
    val out = StringBuilder()
    var i = 0
    var arg = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c != '%' || i == pattern.lastIndex) {
            out.append(c); i++; continue
        }
        if (pattern[i + 1] == '%') { out.append('%'); i += 2; continue }
        var j = i + 1
        var zero = false
        var width = 0
        var precision = -1
        if (j < pattern.length && pattern[j] == '0') { zero = true; j++ }
        while (j < pattern.length && pattern[j].isDigit()) { width = width * 10 + (pattern[j] - '0'); j++ }
        if (j < pattern.length && pattern[j] == '.') {
            j++; precision = 0
            while (j < pattern.length && pattern[j].isDigit()) { precision = precision * 10 + (pattern[j] - '0'); j++ }
        }
        val spec = pattern.getOrNull(j) ?: break
        val value = args.getOrNull(arg++)
        val text = when (spec) {
            's' -> value?.toString() ?: "null"
            'd' -> (value as? Number)?.toLong()?.toString() ?: value.toString()
            'f' -> {
                val n = (value as? Number)?.toDouble() ?: 0.0
                val p = if (precision >= 0) precision else 6
                val factor = generateSequence(1.0) { it * 10 }.elementAt(p)
                val rounded = kotlin.math.round(n * factor) / factor
                val raw = rounded.toString()
                if (p == 0) raw.substringBefore('.') else {
                    val whole = raw.substringBefore('.')
                    val frac = raw.substringAfter('.', "").padEnd(p, '0').take(p)
                    "$whole.$frac"
                }
            }
            'x' -> (value as? Number)?.toLong()?.toString(16) ?: value.toString()
            else -> value?.toString() ?: ""
        }
        val padded = if (width > text.length) (if (zero) "0" else " ").repeat(width - text.length) + text else text
        out.append(padded)
        i = j + 1
    }
    return out.toString()
}
