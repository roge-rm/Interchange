package com.rm.interchange.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal actual class PlatformLock actual constructor() {
    private val delegate = java.util.concurrent.locks.ReentrantLock()

    actual fun lock() = delegate.lock()
    actual fun unlock() = delegate.unlock()
}

internal actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.IO

internal actual fun <T : Any> threadValue(create: () -> T): () -> T =
    ThreadLocal.withInitial(create)::get
