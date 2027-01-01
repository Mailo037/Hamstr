package java.util

fun <T> MutableSet<T>.removeIf(predicate: (T) -> Boolean): Boolean {
    val gone = filter(predicate)
    gone.forEach { remove(it) }
    return gone.isNotEmpty()
}

fun <T> MutableCollection<T>.removeIf(predicate: (T) -> Boolean): Boolean {
    val gone = filter(predicate)
    gone.forEach { remove(it) }
    return gone.isNotEmpty()
}
