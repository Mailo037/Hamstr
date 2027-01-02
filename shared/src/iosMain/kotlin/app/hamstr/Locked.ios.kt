package app.hamstr

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.identityHashCode
import platform.Foundation.NSLock
import platform.Foundation.NSRecursiveLock

// One lock per object, by identity: many of these objects are collections, whose own hashCode
// changes with what is in them. Recursive, as on the JVM: locked functions call each other.
private val locks = HashMap<Int, NSRecursiveLock>()
private val guard = NSLock()

@OptIn(ExperimentalNativeApi::class)
@PublishedApi
internal fun hamstrLockFor(lock: Any): NSRecursiveLock {
    val id = lock.identityHashCode()
    guard.lock()
    try {
        return locks.getOrPut(id) { NSRecursiveLock() }
    } finally {
        guard.unlock()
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
