package app.hamstr

import kotlinx.coroutines.CoroutineDispatcher

/** Background work that may block: Dispatchers.IO, which iOS only has as an extension. */
expect val ioDispatcher: CoroutineDispatcher
