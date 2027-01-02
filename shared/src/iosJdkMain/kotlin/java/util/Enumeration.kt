package java.util

interface Enumeration<T> {
    fun hasMoreElements(): Boolean
    fun nextElement(): T
}

fun <T> Enumeration<T>.toList(): List<T> = buildList {
    while (hasMoreElements()) add(nextElement())
}
