package np.com.manjultamrakar.glance.core.animation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicsTest {
    private fun springAfter(frames: Int, damping: Float): Spring = Spring(dampingRatio = damping).apply {
        start(0f, 1000f, 500f)
        repeat(frames) { advance(0.1f / frames) }
    }

    @Test fun springIsFrameRateIndependent() {
        for (damping in listOf(1f, 0.8f)) {
            val slow = springAfter(6, damping)
            val fast = springAfter(12, damping)
            assertEquals(slow.value, fast.value, 0.1f)
            assertEquals(slow.velocity, fast.velocity, 1f)
        }
    }

    @Test fun springSettlesExactlyOnTarget() {
        val spring = Spring().apply { start(0f, 1000f, 0f) }
        var frames = 0
        while (spring.advance(1f / 120f)) assertTrue(++frames < 240)
        assertEquals(1000f, spring.value, 0f)
        assertFalse(spring.isRunning)
    }

    @Test fun criticalSpringDoesNotOvershootFromRest() {
        val spring = Spring().apply { start(0f, 1000f, 0f) }
        while (spring.advance(1f / 60f)) assertTrue(spring.value <= 1000f)
    }

    @Test fun startKeepsGestureVelocity() {
        val spring = Spring().apply { start(0f, 0f, 3000f) }
        spring.advance(0.01f)
        assertTrue(spring.value > 0f)
    }

    @Test fun decayMatchesProjectionAndFrameRate() {
        val slow = Decay().apply { start(0f, 4000f) }
        val fast = Decay().apply { start(0f, 4000f) }
        val end = slow.projectedEnd()
        repeat(6) { slow.advance(1f / 60f) }
        repeat(12) { fast.advance(1f / 120f) }
        assertEquals(slow.value, fast.value, 0.5f)
        while (slow.isRunning) slow.advance(1f / 60f)
        assertEquals(end, slow.value, 12f)
    }
}
