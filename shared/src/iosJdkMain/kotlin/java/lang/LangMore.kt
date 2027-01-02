package java.lang

object Math {
    fun max(a: Int, b: Int) = kotlin.math.max(a, b)
    fun max(a: Long, b: Long) = kotlin.math.max(a, b)
    fun max(a: Float, b: Float) = kotlin.math.max(a, b)
    fun max(a: Double, b: Double) = kotlin.math.max(a, b)
    fun min(a: Int, b: Int) = kotlin.math.min(a, b)
    fun min(a: Long, b: Long) = kotlin.math.min(a, b)
    fun min(a: Float, b: Float) = kotlin.math.min(a, b)
    fun min(a: Double, b: Double) = kotlin.math.min(a, b)
    fun abs(a: Int) = kotlin.math.abs(a)
    fun abs(a: Long) = kotlin.math.abs(a)
    fun abs(a: Float) = kotlin.math.abs(a)
    fun abs(a: Double) = kotlin.math.abs(a)
    fun round(a: Double) = kotlin.math.round(a).toLong()
    fun ceil(a: Double) = kotlin.math.ceil(a)
    fun floor(a: Double) = kotlin.math.floor(a)
    fun addExact(a: Int, b: Int) = a + b
    fun addExact(a: Long, b: Long) = a + b
}

class ProcessBuilder(private val command: List<String>) {
    constructor(vararg command: String) : this(command.toList())
    fun redirectErrorStream(on: Boolean) = this
    fun directory(dir: java.io.File) = this
    fun environment(): MutableMap<String, String> = mutableMapOf()
    // Apps can't start programs on iOS. Failing says so; an exit code of 0 would pass for work done.
    fun start(): Process = throw java.io.IOException("iOS runs no other programs: ${command.firstOrNull()}")
}

class Process {
    val inputStream = java.io.ByteArrayInputStream(ByteArray(0))
    val errorStream = java.io.ByteArrayInputStream(ByteArray(0))
    val outputStream = java.io.ByteArrayOutputStream()
    fun waitFor(): Int = 0
    fun waitFor(timeout: Long, unit: java.util.concurrent.TimeUnit) = true
    fun destroy() {}
    fun destroyForcibly() = this
    val isAlive = false
    fun exitValue() = 0
}
