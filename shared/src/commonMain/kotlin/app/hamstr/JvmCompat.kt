package app.hamstr

/** Wall clock, monotonic clock, process properties and printf, the same on every target. */
expect fun nowMs(): Long
expect fun nowNs(): Long
expect fun sysProp(key: String): String?
expect fun hamstrFormat(pattern: String, vararg args: Any?): String
/** [hamstrFormat] for machines: always a point in decimals, whatever the language. */
expect fun rootFormat(pattern: String, vararg args: Any?): String
