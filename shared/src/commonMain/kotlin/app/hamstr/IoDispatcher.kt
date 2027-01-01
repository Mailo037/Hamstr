package app.hamstr

import kotlinx.coroutines.CoroutineDispatcher

/** Background work: Dispatchers.IO on the JVM, Default on iOS where IO is not public. */
expect val ioDispatcher: CoroutineDispatcher
