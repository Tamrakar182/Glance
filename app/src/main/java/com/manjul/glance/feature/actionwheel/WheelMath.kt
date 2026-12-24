package com.manjul.glance.feature.actionwheel

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Eight directions, clockwise from the top. */
object WheelMath {
    const val NONE = -1
    const val COUNT = 8
    private const val SECTOR = 360f / COUNT

    /**
     * Direction for a finger offset from where the wheel was opened. Inside [deadZone] nothing is selected.
     * The [current] choice holds until the finger is [hysteresis] degrees past its edge, so it never flickers.
     */
    fun select(dx: Float, dy: Float, deadZone: Float, current: Int, hysteresis: Float = 6f): Int {
        if (hypot(dx, dy) < deadZone) return NONE
        val degrees = angle(dx, dy)
        if (current != NONE && distance(degrees, current * SECTOR) <= SECTOR / 2 + hysteresis) return current
        return ((degrees + SECTOR / 2) / SECTOR).toInt() % COUNT
    }

    /** Clockwise from straight up, 0 until 360. */
    fun angle(dx: Float, dy: Float): Float {
        val degrees = Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())).toFloat()
        return if (degrees < 0f) degrees + 360f else degrees
    }

    private fun distance(a: Float, b: Float): Float = abs(a - b).let { if (it > 180f) 360f - it else it }

    /** Keeps the drawn wheel on screen; if the screen is too small it is centred. */
    fun fit(center: Float, extent: Float, min: Float, max: Float): Float =
        if (max - min < extent * 2) (min + max) / 2 else center.coerceIn(min + extent, max - extent)
}
