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
                var factor = 1L
                repeat(p) { factor *= 10 }
                // In whole units of the last digit: a Double's own text turns to 1.0E7 for big numbers.
                val units = kotlin.math.floor(kotlin.math.abs(n) * factor + 0.5).toLong()
                val sign = if (n < 0 && units > 0) "-" else ""
                if (p == 0) "$sign$units" else "$sign${units / factor}." + (units % factor).toString().padStart(p, '0')
            }
            // Negative numbers as the JVM writes them, in two's complement of their own size: a byte is two digits.
            'x' -> when (value) {
                is Byte -> value.toUByte().toString(16)
                is Int -> value.toUInt().toString(16)
                is Long -> value.toULong().toString(16)
                else -> value.toString()
            }
            else -> value?.toString() ?: ""
        }
        val padded = if (!zero) text.padStart(width) else if (text.startsWith("-")) "-" + text.drop(1).padStart(width - 1, '0') else text.padStart(width, '0')
        out.append(padded)
        i = j + 1
    }
    return out.toString()
}

// The formatter above never looks at the language.
actual fun rootFormat(pattern: String, vararg args: Any?): String = hamstrFormat(pattern, *args)
