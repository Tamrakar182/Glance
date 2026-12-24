package com.manjul.glance.core.animation

import android.animation.ValueAnimator
import android.os.Build
import android.view.Choreographer
import com.manjul.glance.BuildConfig
import com.manjul.glance.core.debug.Inspector

/**
 * Calls [step] once per display frame until it returns false. Nothing is scheduled while stopped.
 * Transitions follow the chosen animation speed; scrolling, which belongs to the finger, does not.
 */
class FrameLoop(private val isTransition: Boolean = true, private val step: (seconds: Float) -> Boolean) {
    private val choreographer = Choreographer.getInstance()
    private var lastNanos = 0L
    var isRunning = false
        private set
    private val callback = Choreographer.FrameCallback(::onFrame)

    fun start() {
        if (isRunning) return
        isRunning = true
        if (BuildConfig.DEBUG) Inspector.activeAnimations++
        lastNanos = 0L
        choreographer.postFrameCallback(callback)
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        if (BuildConfig.DEBUG) Inspector.activeAnimations--
        choreographer.removeFrameCallback(callback)
    }

    private fun onFrame(nanos: Long) {
        // The first frame only sets the time origin; later gaps are capped so a stall cannot cause a jump.
        val seconds = if (lastNanos == 0L) 0f else ((nanos - lastNanos) / 1e9f).coerceAtMost(MAX_STEP)
        lastNanos = nanos
        val speed = if (isTransition && speed > 0f) speed else 1f
        val slowdown = if (BuildConfig.DEBUG && Inspector.slow.on) SLOW_MOTION else 1f
        if (step(seconds * speed / slowdown / durationScale())) {
            if (isRunning) choreographer.postFrameCallback(callback)
        } else if (isRunning) {
            isRunning = false
            if (BuildConfig.DEBUG) Inspector.activeAnimations--
        }
    }

    companion object {
        private const val MAX_STEP = 0.05f
        private const val SLOW_MOTION = 5f

        /** 1 is the designed speed, 0 means no motion. */
        var speed = 1f

        /** False when animations are off in Glance or in Android; callers should jump to the end state. */
        val animationsEnabled: Boolean
            get() = speed > 0f && ValueAnimator.areAnimatorsEnabled() && !(BuildConfig.DEBUG && Inspector.still.on)

        private fun durationScale(): Float =
            if (Build.VERSION.SDK_INT >= 33) ValueAnimator.getDurationScale().coerceAtLeast(0.1f) else 1f
    }
}
