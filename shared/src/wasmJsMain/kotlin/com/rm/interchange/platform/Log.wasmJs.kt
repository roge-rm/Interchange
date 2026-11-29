package com.rm.interchange.platform

actual fun logLine(text: String): Unit = js("console.info(text)")
