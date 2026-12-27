package np.com.manjultamrakar.glance.feature.actionwheel

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

object WheelMath {
    const val NONE = -1

    fun select(dx: Float, dy: Float, deadZone: Float, count: Int, current: Int, hysteresis: Float = 6f): Int {
        if (count == 0 || hypot(dx, dy) < deadZone) return NONE
        val sector = 360f / count
        val degrees = angle(dx, dy)
        if (current != NONE && distance(degrees, current * sector) <= sector / 2 + hysteresis) return current
        return ((degrees + sector / 2) / sector).toInt() % count
    }

    fun angle(dx: Float, dy: Float): Float {
        val degrees = Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())).toFloat()
        return if (degrees < 0f) degrees + 360f else degrees
    }

    fun compass(index: Int, count: Int): Int = (index * 8f / count).roundToInt() % 8

    private fun distance(a: Float, b: Float): Float = abs(a - b).let { if (it > 180f) 360f - it else it }

    fun fit(center: Float, extent: Float, min: Float, max: Float): Float =
        if (max - min < extent * 2) (min + max) / 2 else center.coerceIn(min + extent, max - extent)
}
