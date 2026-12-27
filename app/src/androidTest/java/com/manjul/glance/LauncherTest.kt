package com.manjul.glance

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.feature.actionwheel.BuiltIn
import com.manjul.glance.feature.actionwheel.WheelAction
import com.manjul.glance.feature.sets.AppSet
import com.manjul.glance.integration.launcher.AppKey
import com.manjul.glance.navigation.Workspace
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.ref.WeakReference

/** Drives the real launcher. Changes no settings. */
@RunWith(AndroidJUnit4::class)
class LauncherTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var workspace: Workspace

    @Before fun open() {
        val context = instrumentation.targetContext
        // The system may have restarted Glance as the home screen already, so attach to whatever instance is in front.
        context.startActivity(
            Intent(context, MainActivity::class.java).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        var activity: Activity? = null
        waitUntil("Glance in front") {
            instrumentation.runOnMainSync {
                activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
            }
            activity?.hasWindowFocus() == true
        }
        workspace = activity!!.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as Workspace
        onMain { workspace.goHome(animate = false) }
    }

    @After fun close() = onMain { workspace.goHome(animate = false) }

    @Test fun pinchOpensCustomizeAndBackLeavesIt() {
        val x = workspace.width / 2f
        val y = workspace.height * 0.4f
        pinch(x, y, from = workspace.width * 0.35f, to = workspace.width * 0.08f)
        waitUntil("customize mode") { workspace.isCustomizing }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitUntil("Home again") { !workspace.isCustomizing && !workspace.isSettingsOpen }
    }

    @Test fun spreadingFingersDoesNothing() {
        pinch(workspace.width / 2f, workspace.height * 0.4f, from = workspace.width * 0.08f, to = workspace.width * 0.35f)
        SystemClock.sleep(300)
        assertFalse(workspace.isCustomizing)
        assertFalse(workspace.isDrawerOpen)
    }

    @Test fun everyControlIsLabelledAndLargeEnough() {
        val open = linkedMapOf<String, () -> Unit>(
            "home" to {},
            "dashboard" to { workspace.openDashboard() },
            "pocket" to { workspace.openPocket() },
            "drawer" to { workspace.openDrawer(search = false) },
            "settings" to { workspace.openSettings() },
            "wheel" to { (workspace.context as MainActivity).openWheel() },
        )
        val smallest = 48 * instrumentation.targetContext.resources.displayMetrics.density - 2
        for ((name, show) in open) {
            onMain { workspace.goHome(animate = false); show() }
            SystemClock.sleep(900)
            val controls = ArrayList<AccessibilityNodeInfo>()
            // The first read can come before the accessibility service has connected.
            waitUntil("$name to offer something to TalkBack") {
                controls.clear()
                collect(instrumentation.uiAutomation.rootInActiveWindow, controls)
                controls.isNotEmpty()
            }
            val bounds = Rect()
            for (control in controls) {
                assertFalse("$name has an unlabelled control", control.contentDescription.isNullOrBlank() && control.text.isNullOrBlank())
                control.getBoundsInScreen(bounds)
                val label = "$name: ${control.contentDescription ?: control.text} is $bounds"
                assertTrue(label, bounds.width() >= smallest && bounds.height() >= smallest)
            }
        }
    }

    @Test fun aRecreatedActivityIsNotLeaked() {
        onMain { workspace.openDashboard() }
        SystemClock.sleep(600)
        val old = WeakReference(workspace.context as Activity)
        onMain { (workspace.context as Activity).recreate() }
        waitUntil("the old activity to end") { old.get()?.isDestroyed != false }
        open()
        waitUntil("the old activity to be freed") {
            Runtime.getRuntime().gc()
            old.get() == null
        }
    }

    /** Beside an edge the wheel is drawn away from the finger, so a tap must count where the wheel is, not where the hold was. */
    @Test fun afterHoldingStillATapInTheMiddleOfTheWheelOnlyClosesIt() {
        val x = 12 * workspace.resources.displayMetrics.density
        val y = workspace.height * 0.4f
        val start = SystemClock.uptimeMillis()
        send(start, MotionEvent.ACTION_DOWN, 1, x, y, 0f)
        SystemClock.sleep(1200)
        send(start, MotionEvent.ACTION_UP, 1, x, y, 0f)
        waitUntil("the wheel") { workspace.isWheelOpen }
        SystemClock.sleep(300)
        val middle = workspace.width / 2f
        val tap = SystemClock.uptimeMillis()
        send(tap, MotionEvent.ACTION_DOWN, 1, middle, y, 0f)
        send(tap, MotionEvent.ACTION_UP, 1, middle, y, 0f)
        waitUntil("the wheel to close") { !workspace.isWheelOpen }
        onMain { assertFalse("the tap ran an action", workspace.goBack()) }
    }

    @Test fun aSetOpensAsAWheelAndBackLeadsToTheFirstOne() {
        openTestWheel()
        dragFromTheMiddle(up = true, restMs = 0)
        waitUntil("the set") { isShowing("com.example.one") }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitUntil("the wheel again") { isShowing("Test set, set of apps") }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitUntil("the wheel to close") { !workspace.isWheelOpen }
    }

    /** The finger is far from the middle when the set opens under it, so lifting there must not choose anything. */
    @Test fun restingOnASetOpensItUnderTheFinger() {
        openTestWheel()
        dragFromTheMiddle(up = true, restMs = 1200)
        waitUntil("the set") { isShowing("com.example.one") }
        assertTrue("lifting chose something", workspace.isWheelOpen)
    }

    @Test fun twoActionsShareTheWholeCircle() {
        openTestWheel()
        // Well off to the side, which with eight directions would be another one.
        dragFromTheMiddle(up = false, restMs = 0, sideways = 0.8f)
        waitUntil("the dashboard") { !workspace.isWheelOpen && workspace.showing == "dashboard" }
    }

    @Test fun holdingAndDraggingSwapsTwoApps() = swapsTwoApps(holdMs = 900) { config ->
        workspace.openSet(config, Palette.of(config), config.sets[0])
    }

    @Test fun arrangingSwapsWithoutHolding() = swapsTwoApps(holdMs = 0) { config ->
        workspace.arrangeWheel(config, Palette.of(config), config.sets[0])
    }

    /** The set exists only here, so saving the swap changes nothing on this phone. */
    private fun swapsTwoApps(holdMs: Long, open: (GlanceConfig) -> Unit) {
        val apps = listOf("one", "two", "three", "four").map { AppKey("com.example.$it", "a", 0) }
        val config = GlanceConfig(sets = listOf(AppSet(987_654, "Test set", apps)))
        onMain { open(config) }
        waitUntil("the set") { isShowing("com.example.one") }
        val before = apps.map { boundsOf(it.packageName) }
        val place = IntArray(2).also { workspace.getLocationOnScreen(it) }
        fun x(i: Int) = before[i].exactCenterX() - place[0]
        fun y(i: Int) = before[i].exactCenterY() - place[1]
        val start = SystemClock.uptimeMillis()
        send(start, MotionEvent.ACTION_DOWN, 1, x(0), y(0), 0f)
        SystemClock.sleep(holdMs)
        for (step in 1..10) {
            SystemClock.sleep(12)
            send(start, MotionEvent.ACTION_MOVE, 1, x(0) + (x(2) - x(0)) * step / 10, y(0) + (y(2) - y(0)) * step / 10, 0f)
        }
        send(start, MotionEvent.ACTION_UP, 1, x(2), y(2), 0f)
        waitUntil("the swap") { isShowing("com.example.one") && boundsOf("com.example.one") == before[2] }
        assertEquals(listOf(before[2], before[1], before[0], before[3]), apps.map { boundsOf(it.packageName) })
        assertTrue(workspace.isWheelOpen)
    }

    private fun boundsOf(label: String): Rect {
        val controls = ArrayList<AccessibilityNodeInfo>()
        collect(instrumentation.uiAutomation.rootInActiveWindow, controls)
        return Rect().also { bounds -> controls.first { it.contentDescription == label }.getBoundsInScreen(bounds) }
    }

    @Test fun homeClosesEverything() {
        onMain { workspace.openDrawer(search = false) }
        onMain { workspace.goHome(animate = true) }
        waitUntil("drawer closed") { !workspace.isDrawerOpen }
        assertEquals(false, workspace.isSettingsOpen)
    }

    /** A set above and the dashboard below. The configuration is only shown, never saved. */
    private fun openTestWheel() {
        val config = GlanceConfig(
            sets = listOf(AppSet(1, "Test set", listOf(AppKey("com.example.one", "a", 0), AppKey("com.example.two", "a", 0)))),
            wheel = listOf(WheelAction.OpenSet(1), WheelAction.System(BuiltIn.DASHBOARD)),
        )
        onMain { workspace.openWheel(config, Palette.of(config), workspace.width / 2f, workspace.height / 2f, held = false) }
        waitUntil("the wheel") { isShowing("Test set, set of apps") }
    }

    private fun dragFromTheMiddle(up: Boolean, restMs: Long, sideways: Float = 0f) {
        val x = workspace.width / 2f
        val y = workspace.height / 2f
        val reach = 80 * workspace.resources.displayMetrics.density
        val start = SystemClock.uptimeMillis()
        send(start, MotionEvent.ACTION_DOWN, 1, x, y, 0f)
        for (step in 1..8) {
            SystemClock.sleep(12)
            send(start, MotionEvent.ACTION_MOVE, 1, x + sideways * reach * step / 8, y + (if (up) -reach else reach) * step / 8, 0f)
        }
        SystemClock.sleep(restMs)
        send(start, MotionEvent.ACTION_UP, 1, x + sideways * reach, y + if (up) -reach else reach, 0f)
    }

    private fun isShowing(label: String): Boolean {
        val controls = ArrayList<AccessibilityNodeInfo>()
        collect(instrumentation.uiAutomation.rootInActiveWindow, controls)
        return controls.any { it.contentDescription == label }
    }

    private fun collect(node: AccessibilityNodeInfo?, into: MutableList<AccessibilityNodeInfo>) {
        if (node == null) return
        if (node.isClickable && node.isVisibleToUser) into += node
        for (i in 0 until node.childCount) collect(node.getChild(i), into)
    }

    private fun onMain(action: () -> Unit) = instrumentation.runOnMainSync(action)

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 5000
        while (!condition()) {
            assertTrue("Timed out waiting for $what", SystemClock.uptimeMillis() < end)
            SystemClock.sleep(30)
        }
    }

    /** Two fingers, side by side, moving between the given distances from the middle. */
    private fun pinch(x: Float, y: Float, from: Float, to: Float) {
        val start = SystemClock.uptimeMillis()
        send(start, MotionEvent.ACTION_DOWN, 1, x, y, from)
        send(start, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, x, y, from)
        for (step in 1..12) {
            SystemClock.sleep(12)
            send(start, MotionEvent.ACTION_MOVE, 2, x, y, from + (to - from) * step / 12)
        }
        send(start, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, x, y, to)
        send(start, MotionEvent.ACTION_UP, 1, x, y, to)
    }

    private fun send(start: Long, action: Int, fingers: Int, x: Float, y: Float, distance: Float) {
        val properties = Array(fingers) { i ->
            MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        val coordinates = Array(fingers) { i ->
            MotionEvent.PointerCoords().apply { this.x = if (i == 0) x - distance else x + distance; this.y = y; pressure = 1f; size = 1f }
        }
        val event = MotionEvent.obtain(
            start, SystemClock.uptimeMillis(), action, fingers, properties, coordinates, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        // Over a wallpaper Android sends touches to it as well, and newer versions reject sendPointerSync for that.
        assertTrue("touch was not delivered", instrumentation.uiAutomation.injectInputEvent(event, true))
        event.recycle()
    }
}
