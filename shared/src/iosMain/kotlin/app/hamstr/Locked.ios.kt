package app.hamstr

import platform.Foundation.NSLock

@PublishedApi
internal val hamstrLocks = HashMap<Any, NSLock>()
@PublishedApi
internal val hamstrLockGuard = NSLock()

@PublishedApi
internal fun hamstrLockFor(lock: Any): NSLock {
    hamstrLockGuard.lock()
    try {
        return hamstrLocks.getOrPut(lock) { NSLock() }
    } finally {
        hamstrLockGuard.unlock()
    }
}

actual inline fun <R> locked(lock: Any, block: () -> R): R {
    val held = hamstrLockFor(lock)
    held.lock()
    try {
        return block()
    } finally {
        held.unlock()
    }
}
