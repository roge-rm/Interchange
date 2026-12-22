package com.rm.interchange.ui

actual fun hasMouse(): Boolean = true

actual val commandIsMeta: Boolean = System.getProperty("os.name").startsWith("Mac")

actual fun reservedKey(name: String): Boolean = false
