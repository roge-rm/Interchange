package com.rm.interchange.map

import kotlin.math.round

/** The Night setting: none, day and night in turn, or night all the time. [key] is how it's saved. */
enum class NightMode(val key: String) {
    Off("off"), Cycle("cycle"), Always("always");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }

        /** What it is till it's set: Off where memory is low, by the same test as [Zoom.SHARPEST]. */
        fun usual(heap: Long = heapBytes()) = if (heap >= Zoom.PLENTY) Cycle else Off
    }
}

/**
 * How dark it is on the map, going round day, dusk, night and dawn in real time, the same at every game speed, and
 * holding while the game's paused. Drawing only.
 */
class NightClock {
    /** Milliseconds into the round. */
    private var at = 0L
    private var last = -1L
    /** How long this round's night is, taken as each round begins so the light never jumps. */
    private var night = NIGHT

    /** Moves on to [now], in milliseconds, and gives how dark it is, 0 by day up to 1, in steps of 1/[STEPS]. */
    fun level(mode: NightMode, now: Long, paused: Boolean, winter: Boolean): Float {
        // A long gap, as when the app was away, counts as one slow frame.
        val gone = if (last < 0) 0L else (now - last).coerceIn(0L, LONGEST)
        last = now
        if (mode == NightMode.Off) return 0f
        if (mode == NightMode.Always) return 1f
        if (!paused) at += gone
        if (at >= DAY + DUSK + night + DAWN) {
            at = 0
            night = if (winter) WINTER_NIGHT else NIGHT
        }
        return round(darkAt(at, night) * STEPS) / STEPS
    }

    companion object {
        const val DAY = 360_000L
        const val DUSK = 60_000L
        const val NIGHT = 120_000L
        const val WINTER_NIGHT = 180_000L
        const val DAWN = 60_000L
        const val STEPS = 256f
        private const val LONGEST = 250L

        /** How dark it is [at] into a round whose night is [night] long. */
        fun darkAt(at: Long, night: Long): Float {
            val dusk = at - DAY
            val dawn = dusk - DUSK - night
            return when {
                dusk <= 0 -> 0f
                dusk < DUSK -> ease(dusk / DUSK.toFloat())
                dawn <= 0 -> 1f
                dawn < DAWN -> 1f - ease(dawn / DAWN.toFloat())
                else -> 0f
            }
        }

        private fun ease(t: Float) = t * t * (3 - 2 * t)
    }
}

/** What map colours are multiplied by when it's [level] dark: rosy at dusk, then a mild cool blue. As red, green and blue. */
internal fun nightTint(level: Float): FloatArray {
    if (level <= 0f) return floatArrayOf(1f, 1f, 1f)
    val dusk = floatArrayOf(0.91f, 0.79f, 0.80f)
    val night = floatArrayOf(0.53f, 0.61f, 0.80f)
    val half = 0.45f
    return FloatArray(3) { if (level < half) 1f + (dusk[it] - 1f) * level / half else dusk[it] + (night[it] - dusk[it]) * (level - half) / (1f - half) }
}

/** How strongly lamps and windows shine when it's [level] dark: on through dusk. */
internal fun lampLevel(level: Float): Float = ((level - 0.15f) / 0.5f).coerceIn(0f, 1f)
