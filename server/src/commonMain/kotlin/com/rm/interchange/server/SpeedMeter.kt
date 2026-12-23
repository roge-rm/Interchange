package com.rm.interchange.server

/**
 * How fast the game really runs, as a multiple of normal speed, over each second or so. Told of the ticks run each
 * frame; a pause or a change of speed starts it over, when it shows the speed asked for till it knows better.
 */
class SpeedMeter {
    private var asked = 1
    private var from = -1L
    private var ticks = 0

    /** The speed to show: the one asked for, or what's reached when that's well short of it. */
    var shown = 1
        private set

    /** Ticks a second over the last window, 0 till there's been one. */
    var perSecond = 0
        private set

    fun reset(speed: Int) {
        asked = speed
        shown = speed
        perSecond = 0
        from = -1
        ticks = 0
    }

    /** [ran] ticks run at [speed] by [now], in nanoseconds; 0 for a pause. */
    fun frame(ran: Int, speed: Int, now: Long) {
        if (ran == 0 || speed != asked) reset(speed)
        if (ran == 0) return
        if (from < 0) {
            // The time it took to run the first frame isn't known, so it only starts the clock.
            from = now
            return
        }
        ticks += ran
        val nanos = now - from
        if (nanos < WINDOW) return
        perSecond = (ticks * 1_000_000_000L / nanos).toInt()
        val reached = (perSecond + Game.TICKS_PER_SECOND / 2) / Game.TICKS_PER_SECOND
        // A little short is only the frames falling unevenly.
        shown = if (perSecond * 10 < asked * Game.TICKS_PER_SECOND * 9) reached.coerceIn(1, asked) else asked
        from = now
        ticks = 0
    }

    companion object {
        const val WINDOW = 1_000_000_000L
    }
}
