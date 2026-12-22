package com.rm.interchange.platform

/** What the app tells the screen about being put away and brought back, and what it can ask of a desktop window. */
object Lifecycle {
    /** Called when the app is put away: the game saves itself. */
    var onHide: (() -> Unit)? = null

    /**
     * Saves the current game before a desktop window can close: [done] is called once it may, or [stay] if the save
     * failed and the player stays.
     */
    var onQuit: ((done: () -> Unit, stay: () -> Unit) -> Unit)? = null

    /** Called when the app is brought back. */
    var onShow: (() -> Unit)? = null

    /** The window, on desktop; null where the app has none of its own, as on a phone or in a browser. */
    var window: AppWindow? = null
}

/** A desktop window. [fullScreen] can be watched by the screen. */
interface AppWindow {
    var fullScreen: Boolean
    /** Closes the app, as the window's close button does. */
    fun quit()
}
