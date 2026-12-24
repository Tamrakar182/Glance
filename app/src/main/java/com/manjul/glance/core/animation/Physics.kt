package com.manjul.glance.core.animation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Damped spring solved analytically, so the result does not depend on frame rate.
 * Velocity is in units per second and survives retargeting.
 */
class Spring(
    private val stiffness: Float = 420f,
    private val dampingRatio: Float = 1f,
    private val restDistance: Float = 0.5f,
    private val restVelocity: Float = 10f,
) {
    var value = 0f
        private set
    var velocity = 0f
        private set
    var target = 0f
        private set
    var isRunning = false
        private set

    fun snapTo(newValue: Float) {
        value = newValue
        target = newValue
        velocity = 0f
        isRunning = false
    }

    fun start(from: Float, to: Float, initialVelocity: Float) {
        value = from
        target = to
        velocity = initialVelocity
        isRunning = true
        settleIfAtRest()
    }

    /** Advances by [seconds]; returns true while still moving. */
    fun advance(seconds: Float): Boolean {
        if (!isRunning || seconds <= 0f) return isRunning
        val omega = sqrt(stiffness)
        val offset = value - target
        if (dampingRatio < 1f) {
            val damped = omega * sqrt(1f - dampingRatio * dampingRatio)
            val decay = exp(-dampingRatio * omega * seconds)
            val b = (velocity + dampingRatio * omega * offset) / damped
            val c = cos(damped * seconds)
            val s = sin(damped * seconds)
            val next = decay * (offset * c + b * s)
            velocity = decay * damped * (b * c - offset * s) - dampingRatio * omega * next
            value = target + next
        } else {
            // Over-damped ratios are treated as critical: the launcher has no use for slower settling.
            val decay = exp(-omega * seconds)
            val b = velocity + omega * offset
            val next = (offset + b * seconds) * decay
            velocity = b * decay - omega * next
            value = target + next
        }
        settleIfAtRest()
        return isRunning
    }

    private fun settleIfAtRest() {
        if (abs(value - target) < restDistance && abs(velocity) < restVelocity) snapTo(target)
    }
}

/** Exponential velocity decay for flings, also independent of frame rate. */
class Decay(private val friction: Float = 2.1f, private val restVelocity: Float = 20f) {
    var value = 0f
        private set
    var velocity = 0f
        private set
    val isRunning: Boolean get() = velocity != 0f

    fun start(from: Float, initialVelocity: Float) {
        value = from
        velocity = if (abs(initialVelocity) < restVelocity) 0f else initialVelocity
    }

    fun stop() {
        velocity = 0f
    }

    fun projectedEnd(): Float = value + velocity / friction

    fun advance(seconds: Float): Boolean {
        if (!isRunning || seconds <= 0f) return isRunning
        val decay = exp(-friction * seconds)
        value += velocity * (1f - decay) / friction
        velocity *= decay
        if (abs(velocity) < restVelocity) velocity = 0f
        return isRunning
    }
}
