package app.hamstr

actual inline fun <R> locked(lock: Any, block: () -> R): R = synchronized(lock, block)
