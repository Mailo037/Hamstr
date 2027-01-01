package java.util.concurrent

import platform.Foundation.NSLock
import platform.Foundation.timeIntervalSince1970

class ConcurrentHashMap<K, V> : MutableMap<K, V> {
    companion object {
        fun <T> newKeySet(): MutableSet<T> = ConcurrentHashMap<T, Boolean>().let { map ->
            object : AbstractMutableSet<T>() {
                override fun add(element: T) = map.put(element, true) == null
                override fun contains(element: T) = map.containsKey(element)
                override fun remove(element: T) = map.remove(element) != null
                override val size get() = map.size
                override fun clear() = map.clear()
                override fun iterator() = map.keys.iterator()
            }
        }
    }
    private val map = HashMap<K, V>()
    private val lock = NSLock()
    private inline fun <R> locked(block: () -> R): R {
        lock.lock(); try { return block() } finally { lock.unlock() }
    }
    override val size: Int get() = locked { map.size }
    override fun isEmpty() = locked { map.isEmpty() }
    override fun containsKey(key: K) = locked { map.containsKey(key) }
    override fun containsValue(value: V) = locked { map.containsValue(value) }
    override fun get(key: K) = locked { map[key] }
    override fun put(key: K, value: V) = locked { map.put(key, value) }
    override fun remove(key: K) = locked { map.remove(key) }
    override fun putAll(from: Map<out K, V>) = locked { map.putAll(from) }
    override fun clear() = locked { map.clear() }
    // Views, as on the JVM: removing from them removes from the map. They go through the keys and
    // entries there were when asked, so the map may change meanwhile.
    override val keys: MutableSet<K> get() = View({ locked { map.keys.toList() } }, { remove(it) != null })
    override val values: MutableCollection<V> get() = locked { map.values.toMutableList() }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() =
        View({ locked { map.entries.map { Entry(it.key, it.value) } } }, { remove(it.key, it.value) })

    private class Entry<K, V>(override val key: K, override val value: V) : MutableMap.MutableEntry<K, V> {
        override fun setValue(newValue: V): V = throw UnsupportedOperationException()
        override fun equals(other: Any?) = other is Map.Entry<*, *> && other.key == key && other.value == value
        override fun hashCode() = key.hashCode() xor value.hashCode()
    }

    private class View<T>(private val now: () -> List<T>, private val drop: (T) -> Boolean) : AbstractMutableSet<T>() {
        override val size: Int get() = now().size
        override fun add(element: T): Boolean = throw UnsupportedOperationException()
        override fun remove(element: T): Boolean = drop(element)
        override fun iterator(): MutableIterator<T> = object : MutableIterator<T> {
            private val inner = now().iterator()
            private var last: T? = null
            override fun hasNext() = inner.hasNext()
            override fun next(): T = inner.next().also { last = it }
            @Suppress("UNCHECKED_CAST")
            override fun remove() { drop(last as T) }
        }
    }

    fun putIfAbsent(key: K, value: V): V? = locked { map[key] ?: map.put(key, value).let { null } }
    fun compute(key: K, remap: (K, V?) -> V?): V? = locked {
        val next = remap(key, map[key])
        if (next == null) map.remove(key) else map.put(key, next)
        next
    }
    fun remove(key: K, value: V) = locked { if (map[key] == value) { map.remove(key); true } else false }
}

class LinkedBlockingQueue<T> {
    private val items = ArrayDeque<T>()
    private val lock = NSLock()
    fun put(item: T) { lock.lock(); try { items.addLast(item) } finally { lock.unlock() } }
    fun offer(item: T): Boolean { put(item); return true }
    fun poll(): T? { lock.lock(); try { return items.removeFirstOrNull() } finally { lock.unlock() } }
    fun poll(timeout: Long, unit: TimeUnit): T? {
        val end = platform.Foundation.NSDate().timeIntervalSince1970 * 1000 + unit.toMillis(timeout)
        while (platform.Foundation.NSDate().timeIntervalSince1970 * 1000 < end) {
            poll()?.let { return it }
            platform.Foundation.NSThread.sleepForTimeInterval(0.01)
        }
        return poll()
    }
    fun take(): T {
        while (true) {
            poll()?.let { return it }
            platform.Foundation.NSThread.sleepForTimeInterval(0.01)
        }
    }
    fun isEmpty() = size == 0
    val size: Int get() { lock.lock(); try { return items.size } finally { lock.unlock() } }
}

enum class TimeUnit {
    MILLISECONDS, SECONDS, NANOSECONDS, MINUTES;
    fun toMillis(value: Long) = when (this) {
        MILLISECONDS -> value
        SECONDS -> value * 1000
        MINUTES -> value * 60_000
        NANOSECONDS -> value / 1_000_000
    }
    fun sleep(value: Long) { platform.Foundation.NSThread.sleepForTimeInterval(toMillis(value) / 1000.0) }
}

class FutureTask<T>(private val work: () -> T) {
    private var result: T? = null
    private var error: Throwable? = null
    private var done = false
    private val lock = NSLock()
    fun run() {
        try { result = work() } catch (e: Throwable) { error = e }
        lock.lock(); done = true; lock.unlock()
    }
    fun get(): T {
        while (true) {
            lock.lock()
            val finished = done
            lock.unlock()
            if (finished) break
            platform.Foundation.NSThread.sleepForTimeInterval(0.01)
        }
        error?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }
    fun get(timeout: Long, unit: TimeUnit) = get()
}

class atomic {
    class AtomicInteger(initial: Int = 0) {
        private var value = initial
        private val lock = NSLock()
        fun get() = value
        fun set(v: Int) { lock.lock(); value = v; lock.unlock() }
        fun incrementAndGet(): Int { lock.lock(); try { value++; return value } finally { lock.unlock() } }
        fun decrementAndGet(): Int { lock.lock(); try { value--; return value } finally { lock.unlock() } }
        fun compareAndSet(expect: Int, update: Int): Boolean {
            lock.lock(); try { if (value != expect) return false; value = update; return true } finally { lock.unlock() }
        }
        fun getAndIncrement(): Int { lock.lock(); try { val v = value; value++; return v } finally { lock.unlock() } }
    }
    class AtomicLong(initial: Long = 0) {
        private var value = initial
        private val lock = NSLock()
        fun get() = value
        fun set(v: Long) { lock.lock(); value = v; lock.unlock() }
        fun incrementAndGet(): Long { lock.lock(); try { value++; return value } finally { lock.unlock() } }
        fun addAndGet(delta: Long): Long { lock.lock(); try { value += delta; return value } finally { lock.unlock() } }
    }
    class AtomicBoolean(initial: Boolean = false) {
        private var value = initial
        private val lock = NSLock()
        fun get() = value
        fun set(v: Boolean) { lock.lock(); value = v; lock.unlock() }
        fun compareAndSet(expect: Boolean, update: Boolean): Boolean {
            lock.lock(); try { if (value != expect) return false; value = update; return true } finally { lock.unlock() }
        }
    }
}

typealias AtomicInteger = atomic.AtomicInteger
typealias AtomicBoolean = atomic.AtomicBoolean
typealias AtomicLong = atomic.AtomicLong

object Executors {
    fun newSingleThreadScheduledExecutor(factory: ((Runnable) -> Thread)? = null) = ScheduledExecutor()
    fun newCachedThreadPool(factory: ((Runnable) -> Thread)? = null) = ScheduledExecutor()
    fun newSingleThreadExecutor() = ScheduledExecutor()
}

fun interface Runnable { fun run() }

class ScheduledExecutor {
    fun execute(command: Runnable) { Thread({ command.run() }).start() }
    fun execute(command: () -> Unit) { Thread(command).start() }
    fun submit(command: () -> Unit): FutureTask<Unit> = FutureTask(command).also { Thread({ it.run() }).start() }
    fun schedule(command: () -> Unit, delay: Long, unit: TimeUnit): ScheduledFuture {
        val future = ScheduledFuture()
        Thread({
            unit.sleep(delay)
            if (!future.cancelled) command()
        }).start()
        return future
    }
}

class ScheduledFuture {
    var cancelled = false
    fun cancel(interrupt: Boolean) { cancelled = true }
}

class CountDownLatch(private var count: Int) {
    private val lock = NSLock()
    fun countDown() { lock.lock(); if (count > 0) count--; lock.unlock() }
    fun await() { while (true) { lock.lock(); val left = count; lock.unlock(); if (left <= 0) return; platform.Foundation.NSThread.sleepForTimeInterval(0.01) } }
    fun await(timeout: Long, unit: TimeUnit): Boolean { await(); return true }
}

class Thread(private val work: () -> Unit, private val name: String? = null) {
    constructor(task: FutureTask<*>, name: String? = null) : this({ task.run() }, name)
    constructor(runnable: Runnable, name: String? = null) : this({ runnable.run() }, name)
    var isDaemon = false
    fun start() {
        val thread = platform.Foundation.NSThread {
            work()
        }
        if (name != null) thread.name = name
        thread.start()
    }
    companion object {
        fun sleep(ms: Long) = platform.Foundation.NSThread.sleepForTimeInterval(ms / 1000.0)
        fun currentThread() = Thread({})
    }
}

class Runtime {
    fun addShutdownHook(thread: Thread) {}
    companion object {
        private val instance = Runtime()
        fun getRuntime() = instance
    }
}
