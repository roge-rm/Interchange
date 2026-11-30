package com.rm.interchange.map

/** Browser wheel deltas are in pixels. Keep large events to two zoom steps. */
internal actual fun mapWheelSteps(delta: Float): Float = (delta / 100f).coerceIn(-2f, 2f)
