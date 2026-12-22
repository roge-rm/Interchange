package com.rm.interchange.ui

actual fun hasMouse(): Boolean = false

actual val commandIsMeta: Boolean = false

actual fun reservedKey(name: String): Boolean = false
