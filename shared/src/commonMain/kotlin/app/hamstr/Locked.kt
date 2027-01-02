package app.hamstr

/** JVM `synchronized`, available on every target. Inline so a `return` inside still leaves the caller. */
expect inline fun <R> locked(lock: Any, block: () -> R): R
