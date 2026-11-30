package com.rm.interchange.map

/** Converts a scroll delta into map zoom steps. */
internal expect fun mapWheelSteps(delta: Float): Float
