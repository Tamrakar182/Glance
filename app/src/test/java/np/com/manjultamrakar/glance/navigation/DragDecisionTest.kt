package np.com.manjultamrakar.glance.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DragDecisionTest {
    @Test fun waitsInsideSlop() = assertEquals(DragAxis.UNDECIDED, classifyDrag(8f, -8f, 10f))

    @Test fun locksToTheDominantAxis() {
        assertEquals(DragAxis.VERTICAL, classifyDrag(5f, -20f, 10f))
        assertEquals(DragAxis.HORIZONTAL, classifyDrag(-20f, 5f, 10f))
    }

    @Test fun diagonalWaitsThenResolves() {
        assertEquals(DragAxis.UNDECIDED, classifyDrag(12f, 12f, 10f))
        assertEquals(DragAxis.VERTICAL, classifyDrag(31f, 32f, 10f))
    }

    @Test fun flickBeatsPosition() {
        assertTrue(settlesOpen(0.1f, 900f, 400f))
        assertFalse(settlesOpen(0.9f, -900f, 400f))
    }

    @Test fun pagesSettleByFlickThenByPosition() {
        assertEquals(2, settledPage(1, 1.2f, 3f, 1f, 2))
        assertEquals(0, settledPage(1, 0.9f, -3f, 1f, 2))
        assertEquals(1, settledPage(1, 1.4f, 0f, 1f, 2))
        assertEquals(2, settledPage(1, 1.6f, 0f, 1f, 2))
    }

    @Test fun reversingAFlickReturnsToTheStartingPage() = assertEquals(1, settledPage(1, 1.3f, -3f, 1f, 2))

    @Test fun pagesNeverSkipOrLeaveTheWorkspace() {
        assertEquals(1, settledPage(0, 1.4f, 9f, 1f, 2))
        assertEquals(0, settledPage(0, -0.2f, -9f, 1f, 2))
        assertEquals(1, settledPage(1, 1.1f, 9f, 1f, 1))
    }

    @Test fun slowReleaseGoesToNearerSide() {
        assertTrue(settlesOpen(0.6f, 0f, 400f))
        assertFalse(settlesOpen(0.4f, 300f, 400f))
    }
}
