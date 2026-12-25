package com.manjul.glance.core.typography

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.os.Handler
import android.os.Looper
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.util.SparseArray
import android.util.TypedValue
import com.manjul.glance.core.diagnostics.Diagnostics
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executor

/**
 * Typefaces and text paints. The bundled font is read once on [io]; every weight is then built from that memory.
 * Paints are created during layout and reused while drawing.
 */
class Type(private val context: Context, io: Executor) {
    private val faces = SparseArray<Typeface>()
    private var fontData: ByteBuffer? = null
    private var whenReady: (() -> Unit)? = null

    /** False until the bundled font is in memory. Nothing should be laid out before then. */
    var isReady = false
        private set

    var systemFont = false
        set(value) {
            if (field != value) faces.clear()
            field = value
        }

    init {
        val main = Handler(Looper.getMainLooper())
        io.execute {
            val data = try {
                Diagnostics.time("font.load") {
                    val bytes = context.assets.open("fonts/HankenGrotesk.ttf").use { it.readBytes() }
                    ByteBuffer.allocateDirect(bytes.size).apply { put(bytes).flip() }
                }
            } catch (e: IOException) {
                Log.e("Glance", "Bundled font is unreadable; using the system font", e)
                Diagnostics.problem("font.load", e)
                null
            }
            main.post {
                fontData = data
                isReady = true
                whenReady?.invoke()
                whenReady = null
            }
        }
    }

    /** Runs [action] now or once the font has loaded. Only the latest caller is kept. */
    fun onReady(action: () -> Unit) {
        if (isReady) action() else whenReady = action
    }

    fun paint(sizeSp: Float, weight: Int, color: Int, tabularDigits: Boolean = false) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face(weight)
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, context.resources.displayMetrics)
            this.color = color
            if (tabularDigits) fontFeatureSettings = "'tnum'"
        }

    private fun face(weight: Int): Typeface = faces[weight] ?: create(weight).also { faces.put(weight, it) }

    private fun create(weight: Int): Typeface {
        val data = fontData
        if (systemFont || data == null) return Typeface.create(Typeface.SANS_SERIF, weight, false)
        val font = Font.Builder(data).setFontVariationSettings("'wght' $weight").setWeight(weight).build()
        return Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build())
            .setSystemFallback("sans-serif")
            .setStyle(FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT))
            .build()
    }
}

val Paint.lineHeight: Float get() = descent() - ascent()

/** Splits [text] into lines no wider than [width], at spaces where there are any. */
fun TextPaint.wrap(text: String, width: Float): List<String> {
    val lines = ArrayList<String>()
    var from = 0
    while (from < text.length) {
        var count = breakText(text, from, text.length, true, width, null).coerceAtLeast(1)
        if (from + count < text.length) {
            val space = text.lastIndexOf(' ', from + count)
            if (space > from) count = space - from
        }
        lines += text.substring(from, from + count)
        from += count
        while (from < text.length && text[from] == ' ') from++
    }
    return lines
}

fun TextPaint.fit(text: String, width: Float): String =
    if (measureText(text) <= width) text else TextUtils.ellipsize(text, this, width, TextUtils.TruncateAt.END).toString()
