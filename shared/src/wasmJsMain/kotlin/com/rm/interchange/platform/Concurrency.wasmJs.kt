package com.rm.interchange.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

// Browser coroutines run on one thread.
internal actual class PlatformLock actual constructor() {
    actual fun lock() = Unit
    actual fun unlock() = Unit
}

internal actual val ioDispatcher: CoroutineDispatcher = Dispatchers.Default

internal actual fun <T : Any> threadValue(create: () -> T): () -> T {
    val value by lazy(create)
    return { value }
}
