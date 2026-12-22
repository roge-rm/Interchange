package com.rm.interchange.ui

actual fun hasMouse(): Boolean = finePointer()

actual val commandIsMeta: Boolean = macBrowser()

actual fun reservedKey(name: String): Boolean = name in BROWSER_KEYS

/** Tabs, windows, reload, the address bar, zoom, full screen and the developer tools. */
private val BROWSER_KEYS = setOf("f5", "f11", "f12") +
    listOf("w", "t", "n", "q", "r", "l", "tab", "pageup", "pagedown", "plus", "equals", "minus", "0", "1", "2", "3", "4", "5", "6", "7", "8", "9").map { KeyMap.CTRL + it }

private fun finePointer(): Boolean = js("window.matchMedia('(pointer: fine)').matches")

private fun macBrowser(): Boolean = js("/Mac/.test(navigator.platform)")
