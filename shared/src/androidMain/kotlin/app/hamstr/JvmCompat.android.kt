package app.hamstr

actual fun nowMs(): Long = System.currentTimeMillis()
actual fun nowNs(): Long = System.nanoTime()
actual fun sysProp(key: String): String? = System.getProperty(key)
actual fun hamstrFormat(pattern: String, vararg args: Any?): String = pattern.format(*args)
actual fun rootFormat(pattern: String, vararg args: Any?): String = pattern.format(java.util.Locale.ROOT, *args)
