package com.rm.interchange.platform

/** What the app tells the screen about being put away and brought back. */
object Lifecycle {
    /** Called when the app is put away: the game saves itself. */
    var onHide: (() -> Unit)? = null

    /** Saves the current game before a desktop window can close. */
    var onQuit: ((done: () -> Unit) -> Unit)? = null

    /** Called when the app is brought back. */
    var onShow: (() -> Unit)? = null
}
