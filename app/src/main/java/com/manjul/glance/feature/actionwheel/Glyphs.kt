package com.manjul.glance.feature.actionwheel

import android.graphics.Path

/** Line glyphs on a 24 by 24 grid, meant to be stroked. */
object Glyphs {
    fun of(action: WheelAction): Path? = (action as? WheelAction.System)?.let { draw(it.action) }

    private fun draw(action: BuiltIn) = Path().apply {
        when (action) {
            BuiltIn.QUICK_NOTE -> { line(4f, 20f, 8f, 19f, 20f, 7f, 17f, 4f, 5f, 16f, 4f, 20f); line(14f, 7f, 17f, 10f) }
            BuiltIn.CREATE_EVENT -> {
                box(4f, 5f, 20f, 20f); line(4f, 10f, 20f, 10f); line(8f, 3f, 8f, 6f); line(16f, 3f, 16f, 6f)
                line(12f, 12.5f, 12f, 17.5f); line(9.5f, 15f, 14.5f, 15f)
            }
            BuiltIn.ADD_EXPENSE -> { line(12f, 4f, 12f, 20f); line(4f, 12f, 20f, 12f) }
            BuiltIn.CALCULATOR -> {
                box(5f, 3f, 19f, 21f); box(8f, 6f, 16f, 9f)
                for (y in listOf(13f, 17f)) for (x in listOf(8.5f, 12f, 15.5f)) line(x - .5f, y, x + .5f, y)
            }
            BuiltIn.FLASHLIGHT -> { line(7f, 3f, 17f, 3f, 17f, 7f, 14f, 11f, 14f, 21f, 10f, 21f, 10f, 11f, 7f, 7f, 7f, 3f); line(12f, 13f, 12f, 15f) }
            BuiltIn.FOCUS_TIMER -> { addCircle(12f, 13f, 8f, Path.Direction.CW); line(12f, 13f, 12f, 8f); line(9f, 2.5f, 15f, 2.5f) }
            BuiltIn.NOTES_APP -> { box(5f, 3f, 19f, 21f); line(8f, 8f, 16f, 8f); line(8f, 12f, 16f, 12f); line(8f, 16f, 13f, 16f) }
            BuiltIn.CAMERA -> {
                line(3f, 7f, 7.5f, 7f, 9f, 4.5f, 15f, 4.5f, 16.5f, 7f, 21f, 7f, 21f, 19f, 3f, 19f, 3f, 7f)
                addCircle(12f, 12.5f, 3.8f, Path.Direction.CW)
            }
            BuiltIn.SEARCH -> { addCircle(10.5f, 10.5f, 6.5f, Path.Direction.CW); line(15.5f, 15.5f, 21f, 21f) }
            BuiltIn.ALARMS -> { addCircle(12f, 13f, 8f, Path.Direction.CW); line(12f, 9f, 12f, 13f, 15f, 15f); line(3f, 6f, 6f, 3f); line(21f, 6f, 18f, 3f) }
            BuiltIn.DASHBOARD -> { line(4f, 5f, 20f, 5f); line(4f, 10f, 14f, 10f); line(4f, 15f, 20f, 15f); line(4f, 20f, 11f, 20f) }
            BuiltIn.SETTINGS -> {
                line(4f, 8f, 13f, 8f); line(17f, 8f, 20f, 8f); addCircle(15f, 8f, 2f, Path.Direction.CW)
                line(4f, 16f, 7f, 16f); line(11f, 16f, 20f, 16f); addCircle(9f, 16f, 2f, Path.Direction.CW)
            }
        }
    }

    private fun Path.line(vararg points: Float) {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
    }

    private fun Path.box(left: Float, top: Float, right: Float, bottom: Float) = addRect(left, top, right, bottom, Path.Direction.CW)
}
