package com.rm.interchange.platform

import kotlinx.coroutines.CoroutineDispatcher

internal expect class PlatformLock() {
    fun lock()
    fun unlock()
}

internal inline fun <T> PlatformLock.withLock(action: () -> T): T {
    lock()
    try {
        return action()
    } finally {
        unlock()
    }
}

internal expect val ioDispatcher: CoroutineDispatcher

internal expect fun <T : Any> threadValue(create: () -> T): () -> T
