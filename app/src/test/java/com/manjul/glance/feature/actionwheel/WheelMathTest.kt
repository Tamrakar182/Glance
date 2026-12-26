package com.manjul.glance.feature.actionwheel

import com.manjul.glance.integration.launcher.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class WheelMathTest {
    private fun at(degrees: Float, current: Int = WheelMath.NONE, distance: Float = 100f): Int {
        val radians = Math.toRadians(degrees.toDouble())
        return WheelMath.select((sin(radians) * distance).toFloat(), (-cos(radians) * distance).toFloat(), 32f, current)
    }

    @Test fun eightDirectionsClockwiseFromUp() {
        for (i in 0 until 8) assertEquals(i, at(i * 45f))
        assertEquals(0, at(350f))
        assertEquals(0, at(20f))
        assertEquals(1, at(25f))
    }

    @Test fun centreSelectsNothing() {
        assertEquals(WheelMath.NONE, at(90f, distance = 20f))
        assertEquals(WheelMath.NONE, at(90f, current = 2, distance = 20f))
    }

    @Test fun choiceHoldsJustPastItsEdge() {
        assertEquals(0, at(27f, current = 0))
        assertEquals(1, at(30f, current = 0))
        assertEquals(0, at(333f, current = 0))
        assertEquals(7, at(330f, current = 0))
    }

    @Test fun wheelStaysOnScreen() {
        assertEquals(150f, WheelMath.fit(10f, 150f, 0f, 400f))
        assertEquals(250f, WheelMath.fit(390f, 150f, 0f, 400f))
        assertEquals(200f, WheelMath.fit(200f, 150f, 0f, 400f))
        assertEquals(100f, WheelMath.fit(10f, 150f, 0f, 200f))
    }

    @Test fun actionsRoundTrip() {
        val key = AppKey("com.a", "com.a.Main", 10)
        val actions = WheelAction.DEFAULTS + WheelAction.App(key, "Name | odd: one") +
            WheelAction.Shortcut(key, "id|with:odd#parts", "New | chat") +
            WheelAction.OpenSet(3) + WheelAction.Empty
        for (action in actions) assertEquals(action, WheelAction.parse(action.encode()))
        for (bad in listOf("", "system:NOPE", "app:x", "shortcut:com.a/b#1|99|short", "set:", "set:x", "other:1")) assertNull(bad, WheelAction.parse(bad))
    }

    private fun assertEquals(expected: Float, actual: Float) = assertEquals(expected, actual, 0.001f)
}
