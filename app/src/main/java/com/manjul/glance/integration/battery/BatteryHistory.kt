package com.manjul.glance.integration.battery

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor

class BatteryState(val percent: Int, val charging: Boolean, val full: Boolean, val source: String?, val celsius: Float?) {
    companion object {
        fun from(intent: Intent): BatteryState? {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return null
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
            return BatteryState(
                percent = level * 100 / scale,
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING,
                full = status == BatteryManager.BATTERY_STATUS_FULL,
                source = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
                    BatteryManager.BATTERY_PLUGGED_AC -> "Mains"
                    BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                    else -> null
                },
                celsius = if (tenths > 0) tenths / 10f else null,
            )
        }
    }
}

data class BatterySample(val time: Long, val percent: Int)

/** Pure rules for the sample list, kept apart from storage. */
object BatterySamples {
    const val WINDOW_MS = 24 * 3_600_000L
    private const val MIN_GAP_MS = 5 * 60_000L

    /** Adds a reading unless it repeats a recent one, and drops anything older than a day or from the future. */
    fun add(samples: List<BatterySample>, next: BatterySample): List<BatterySample> {
        val kept = samples.filter { it.time > next.time - WINDOW_MS && it.time <= next.time }
        val last = kept.lastOrNull() ?: return listOf(next)
        return if (next.time - last.time < MIN_GAP_MS) kept else kept + next
    }

    fun encode(samples: List<BatterySample>) = samples.joinToString(",") { "${it.time}:${it.percent}" }

    fun decode(text: String): List<BatterySample> = text.split(',').mapNotNull {
        val time = it.substringBefore(':').toLongOrNull()
        val percent = it.substringAfter(':', "").toIntOrNull()
        if (time == null || percent == null || percent !in 0..100) null else BatterySample(time, percent)
    }.sortedBy { it.time }
}

/** Readings taken while Glance is on screen. There is no background collection, so gaps are expected. */
class BatteryHistory(context: Context, private val io: Executor) {
    private val prefs by lazy { context.getSharedPreferences("battery", Context.MODE_PRIVATE) }
    private var loaded = false
    var samples: List<BatterySample> = emptyList()
        private set
    var onChange: () -> Unit = {}

    init {
        val main = Handler(Looper.getMainLooper())
        io.execute {
            val stored = prefs.getString(KEY, null)?.let(BatterySamples::decode).orEmpty()
            main.post {
                samples = samples.fold(stored, BatterySamples::add)
                loaded = true
                onChange()
            }
        }
    }

    fun record(percent: Int) {
        val next = BatterySamples.add(samples, BatterySample(System.currentTimeMillis(), percent))
        if (next == samples) return
        samples = next
        if (loaded) io.execute { prefs.edit().putString(KEY, BatterySamples.encode(next)).apply() }
    }

    private companion object {
        const val KEY = "samples"
    }
}
