package np.com.manjultamrakar.glance.navigation

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class DragAxis { UNDECIDED, HORIZONTAL, VERTICAL }

fun classifyDrag(dx: Float, dy: Float, slop: Float): DragAxis {
    val x = abs(dx)
    val y = abs(dy)
    return when {
        x <= slop && y <= slop -> DragAxis.UNDECIDED
        y > x * AXIS_BIAS -> DragAxis.VERTICAL
        x > y * AXIS_BIAS -> DragAxis.HORIZONTAL
        maxOf(x, y) > slop * 3 -> if (y >= x) DragAxis.VERTICAL else DragAxis.HORIZONTAL
        else -> DragAxis.UNDECIDED
    }
}

fun settlesOpen(progress: Float, velocityTowardsOpen: Float, flickVelocity: Float): Boolean = when {
    velocityTowardsOpen > flickVelocity -> true
    velocityTowardsOpen < -flickVelocity -> false
    else -> progress >= 0.5f
}

fun settledPage(from: Int, position: Float, velocity: Float, flick: Float, last: Int): Int {
    val target = when {
        velocity > flick -> floor(position).toInt() + 1
        velocity < -flick -> ceil(position).toInt() - 1
        else -> position.roundToInt()
    }
    return target.coerceIn(maxOf(0, from - 1), minOf(last, from + 1))
}

private const val AXIS_BIAS = 1.2f
