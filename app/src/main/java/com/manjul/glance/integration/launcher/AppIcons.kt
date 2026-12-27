package com.manjul.glance.integration.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import com.manjul.glance.core.diagnostics.Diagnostics
import java.util.concurrent.Executor

/** Round app icons for the wheel, read on [io] and kept in memory. Main thread only, apart from that reading. */
class AppIcons(context: Context, private val io: Executor) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val size = (SIZE_DP * context.resources.displayMetrics.density).toInt()
    /** Null for an app whose icon cannot be read. */
    private val icons = HashMap<AppKey, Bitmap?>()
    private val pending = HashSet<AppKey>()

    /** Told when icons that were missing have arrived. */
    var onLoaded: (() -> Unit)? = null

    operator fun get(key: AppKey): Bitmap? = icons[key]

    fun isKnown(key: AppKey): Boolean = key in icons

    fun load(keys: Collection<AppKey>) {
        val missing = keys.filter { it !in icons && pending.add(it) }
        if (missing.isEmpty()) return
        io.execute {
            val found = Diagnostics.time("icons.load") { missing.map(::read) }
            main.post {
                for ((i, key) in missing.withIndex()) {
                    icons[key] = found[i]
                    pending -= key
                }
                onLoaded?.invoke()
            }
        }
    }

    /** An update can bring a new icon. */
    fun forget(packageName: String) {
        icons.keys.removeAll { it.packageName == packageName }
    }

    private fun read(key: AppKey): Bitmap? {
        val user = users.getUserForSerialNumber(key.userSerial) ?: return null
        return try {
            val intent = Intent().setComponent(ComponentName(key.packageName, key.className))
            launcherApps.resolveActivity(intent, user)?.getIcon(0)?.let(::draw)
        } catch (e: RuntimeException) {
            // Icons are made by other apps, so drawing one can fail in any way.
            Diagnostics.problem("icons.load", e)
            null
        }
    }

    private fun draw(icon: Drawable): Bitmap {
        val square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        if (icon !is AdaptiveIconDrawable) {
            // Older icons bring their own shape.
            icon.setBounds(0, 0, size, size)
            icon.draw(canvas)
            return square
        }
        val bleed = (size * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
        for (layer in arrayOf(icon.background, icon.foreground)) {
            layer?.setBounds(-bleed, -bleed, size + bleed, size + bleed)
            layer?.draw(canvas)
        }
        val round = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        Canvas(round).drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return round
    }

    companion object {
        const val SIZE_DP = 30
    }
}
