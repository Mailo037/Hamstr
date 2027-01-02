package app.hamstr

import platform.Foundation.NSLog

actual object Log {
    actual fun d(tag: String, message: String, error: Throwable?) { print("D", tag, message, error) }
    actual fun i(tag: String, message: String, error: Throwable?) { print("I", tag, message, error) }
    actual fun w(tag: String, message: String, error: Throwable?) { print("W", tag, message, error) }
    actual fun e(tag: String, message: String, error: Throwable?) { print("E", tag, message, error) }

    private fun print(level: String, tag: String, message: String, error: Throwable?) {
        write("$level/$tag: $message")
        error?.let { write("$level/$tag: ${it.stackTraceToString()}") }
    }

    // NSLog reads its first argument as a format: a link's %20 would fetch arguments that aren't there.
    private fun write(text: String) = NSLog(text.replace("%", "%%"))
}
