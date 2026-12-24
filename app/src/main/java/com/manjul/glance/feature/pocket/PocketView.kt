package com.manjul.glance.feature.pocket

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import com.manjul.glance.core.animation.FrameLoop
import com.manjul.glance.core.animation.Spring
import com.manjul.glance.core.rendering.CanvasSurface
import com.manjul.glance.core.rendering.Target
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type
import com.manjul.glance.core.typography.fit
import com.manjul.glance.core.typography.lineHeight

/** The right page: amount, what it was for, and a keypad within thumb reach. */
class PocketView(context: Context, private val type: Type, private val actions: Actions) : CanvasSurface(context) {
    interface Actions {
        fun editDraft(change: (Draft) -> Draft)
        fun editTitle()
        fun chooseMore()
        fun submitExpense()
        fun openCashew()
        fun expenseSaved()
        fun expenseNotSaved()
    }

    private class Text(val text: String, val x: Float, val baseline: Float, val paint: TextPaint, val target: Target?)

    private val texts = ArrayList<Text>()
    private val marks = ArrayList<Target>()
    private val fill = Paint()
    private val rise = Spring(stiffness = 900f, restDistance = 0.01f, restVelocity = 0.1f)
    private val loop = FrameLoop {
        rise.advance(it)
        invalidate()
        rise.isRunning
    }
    private var config = GlanceConfig()
    private var palette = Palette.of(config)
    private var draft = Draft()

    // The newest digit is drawn separately so it can slide in.
    private var amountPaint = TextPaint()
    private var amountHead = ""
    private var amountTail = ""
    private var amountX = 0f
    private var amountTailX = 0f
    private var amountBaseline = 0f

    override val surfaceTitle get() = "Pocket"
    override val workName get() = "layout.pocket"
    override val focusColor get() = palette.accent

    fun show(config: GlanceConfig, palette: Palette, draft: Draft) {
        val typedMore = draft.amount.typed.length > this.draft.amount.typed.length
        this.config = config
        this.palette = palette
        this.draft = draft
        hapticsEnabled = config.haptics
        longPressMs = config.longPressMs
        relayout()
        if (typedMore && isShown && FrameLoop.animationsEnabled) {
            rise.start(1f, 0f, 0f)
            loop.start()
        }
    }

    override fun onDetachedFromWindow() {
        loop.stop()
        super.onDetachedFromWindow()
    }

    override fun layoutContent() {
        texts.clear()
        marks.clear()
        if (!type.isReady) return
        val left = insets.left + dp(28)
        val right = width - insets.right - dp(28)
        val top = insets.top + dp(24)
        val bottom = height - insets.bottom - dp(16)
        if (width > height) {
            val middle = (left + right) / 2
            layoutDetails(left, middle - dp(20), top, bottom)
            if (!draft.handedOver) layoutKeypad(middle + dp(20), right, top, bottom)
        } else {
            val keypadHeight = ((bottom - top) * 0.46f).coerceIn(dp(48) * 5, dp(68) * 5)
            layoutDetails(left, right, top, if (draft.handedOver) bottom else bottom - keypadHeight - dp(8))
            if (!draft.handedOver) layoutKeypad(left, right, bottom - keypadHeight, bottom)
        }
    }

    private fun layoutDetails(left: Float, right: Float, top: Float, bottom: Float) {
        val small = type.paint(15f, 500, palette.secondary)
        var y = top
        texts += Text(config.currency, left, y - small.ascent(), small, null)
        y += small.lineHeight

        amountPaint = type.paint(64f, 350, if (draft.amount.typed.isEmpty()) palette.muted else palette.primary, true)
        val shown = draft.amount.display(config.currency)
        val measured = amountPaint.measureText(shown)
        if (measured > right - left) amountPaint.textSize *= (right - left) / measured
        amountHead = shown.dropLast(1)
        amountTail = shown.takeLast(1)
        amountX = left
        amountTailX = left + amountPaint.measureText(amountHead)
        amountBaseline = y - amountPaint.ascent()
        val amountTarget = Target(ID_AMOUNT, "Amount ${config.currency} $shown")
        amountTarget.place(left, y, right, y + amountPaint.lineHeight)
        y += amountPaint.lineHeight

        if (draft.handedOver) {
            layoutConfirmation(left, right, y + dp(24))
            return
        }
        val describe = type.paint(17f, 450, if (draft.title.isEmpty()) palette.secondary else palette.primary)
        val title = describe.fit(draft.title.ifEmpty { "Add description" }, right - left - dp(64))
        val spoken = if (draft.title.isEmpty()) "Add description" else "Description ${draft.title}, edit"
        val titleTarget = Target(ID_TITLE, spoken, onTap = actions::editTitle)
        titleTarget.place(left, y, left + describe.measureText(title), y + describe.lineHeight)
        texts += Text(title, left, y - describe.ascent(), describe, titleTarget)
        val moreBaseline = y - describe.ascent()
        val moreTop = y
        y += describe.lineHeight + dp(16)
        val before = targets.size

        // Most useful first; whatever does not fit on a short screen is left out rather than squeezed.
        y = flow(config.categories, draft.category, ID_CATEGORY, "Category", left, right, y, bottom) { name ->
            actions.editDraft { it.copy(category = if (it.category == name) null else name) }
        }
        y = flow(config.accounts, draft.account, ID_ACCOUNT, "Account", left, right, y + dp(8), bottom) { name ->
            actions.editDraft { it.copy(account = if (it.account == name) null else name) }
        }
        flow(config.presets.map { it.name }, null, ID_PRESET, "Preset", left, right, y + dp(8), bottom) { name ->
            config.presets.firstOrNull { it.name == name }?.let { preset -> actions.editDraft(preset::applyTo) }
        }
        // On short screens the rest moves behind one word instead of disappearing.
        if (targets.size - before < config.categories.size + config.accounts.size + config.presets.size) {
            val more = type.paint(17f, 550, palette.primary)
            val moreWidth = more.measureText(MORE)
            val target = Target(ID_MORE, "More: accounts, presets and categories", onTap = actions::chooseMore)
            target.place(right - moreWidth, moreTop, right, moreTop + more.lineHeight)
            texts += Text(MORE, right - moreWidth, moreBaseline, more, target)
        }
    }

    /** Words set like a sentence that wraps; the chosen one is underlined in the accent. */
    private fun flow(
        words: List<String>, chosen: String?, firstId: Int, kind: String,
        left: Float, right: Float, top: Float, bottom: Float, pick: (String) -> Unit,
    ): Float {
        val normal = type.paint(17f, 450, if (kind == "Category") palette.primary else palette.secondary)
        val strong = type.paint(17f, 650, palette.primary)
        val row = maxOf(dp(48), normal.lineHeight + dp(12))
        var x = left
        var y = top
        if (words.isEmpty() || y + row > bottom) return top
        for ((i, word) in words.withIndex()) {
            val selected = word == chosen
            val paint = if (selected) strong else normal
            val text = paint.fit(word, right - left)
            val wordWidth = paint.measureText(text)
            if (x > left && x + wordWidth > right) {
                x = left
                y += row
                if (y + row > bottom) return y
            }
            val target = Target(firstId + i, "$kind $word${if (selected) ", selected" else ""}", onTap = {
                tick(HapticFeedbackConstants.CLOCK_TICK)
                pick(word)
            })
            // Neighbouring words share the gap between them, so each stays wide enough to hit.
            target.bounds.set((x - dp(10)).toInt(), y.toInt(), (x + maxOf(wordWidth, dp(28)) + dp(10)).toInt(), (y + row).toInt())
            targets += target
            if (selected) marks += target
            texts += Text(text, x, y + (row - paint.lineHeight) / 2 - paint.ascent(), paint, target)
            x += maxOf(wordWidth, dp(28)) + dp(20)
        }
        return y + row
    }

    private fun layoutConfirmation(left: Float, right: Float, top: Float) {
        val body = type.paint(20f, 450, palette.primary)
        val small = type.paint(15f, 450, palette.secondary)
        var y = top
        val summary = listOfNotNull(draft.title.ifEmpty { null }, draft.category, draft.account).joinToString("  ·  ")
        if (summary.isNotEmpty()) {
            texts += Text(small.fit(summary, right - left), left, y - small.ascent(), small, null)
            y += small.lineHeight + dp(20)
        }
        val spoken = Target(ID_STATUS, "Handed to Cashew. Did you save it there?")
        spoken.place(left, y, right, y + body.lineHeight + small.lineHeight)
        texts += Text("Handed to Cashew", left, y - body.ascent(), body, spoken)
        y += body.lineHeight
        texts += Text(small.fit("Cashew can't confirm it. Did you save it?", right - left), left, y - small.ascent(), small, spoken)
        y += small.lineHeight + dp(20)
        val strong = type.paint(22f, 600, if (palette.isDark) palette.accent else palette.primary)
        val plain = type.paint(22f, 500, palette.primary)
        for ((id, label, run) in listOf(
            Triple(ID_SAVED, "Yes, clear it", actions::expenseSaved),
            Triple(ID_NOT_SAVED, "No, keep editing", actions::expenseNotSaved),
            Triple(ID_OPEN, "Open Cashew", actions::openCashew),
        )) {
            val paint = if (id == ID_SAVED) strong else plain
            val target = Target(id, label, onTap = run)
            target.bounds.set((left - dp(8)).toInt(), y.toInt(), right.toInt(), (y + dp(56)).toInt())
            targets += target
            texts += Text(label, left, y + (dp(56) - paint.lineHeight) / 2 - paint.ascent(), paint, target)
            y += dp(56)
        }
    }

    private fun layoutKeypad(left: Float, right: Float, top: Float, bottom: Float) {
        val row = (bottom - top) / 5
        val cell = (right - left) / 3
        val digits = type.paint(30f, 400, palette.primary)
        val symbol = type.paint(24f, 400, palette.primary)
        for ((i, key) in KEYS.withIndex()) {
            val x = left + cell * (i % 3)
            val y = top + row * (i / 3)
            val target = when (key) {
                '<' -> Target(
                    ID_KEY + i, "Delete", "Clear amount",
                    onLongPress = { actions.editDraft { it.copy(amount = Amount()) } },
                    onTap = { press { it.backspace() } },
                )
                else -> Target(ID_KEY + i, if (key == '.') "Decimal point" else "$key", onTap = { press { it.press(key) } })
            }
            target.bounds.set(x.toInt(), y.toInt(), (x + cell).toInt(), (y + row).toInt())
            targets += target
            val paint = if (key == '<') symbol else digits
            val label = if (key == '<') "Del" else key.toString()
            texts += Text(label, x + (cell - paint.measureText(label)) / 2, y + (row - paint.lineHeight) / 2 - paint.ascent(), paint, target)
        }
        val y = top + row * 4
        val ready = !draft.amount.isZero
        val open = type.paint(17f, 450, palette.secondary)
        val submit = type.paint(22f, 650, if (!ready) palette.muted else if (palette.isDark) palette.accent else palette.primary)
        val openTarget = Target(ID_OPEN, "Open Cashew", onTap = actions::openCashew)
        openTarget.bounds.set((left - dp(8)).toInt(), y.toInt(), (left + cell * 1.5f).toInt(), (y + row).toInt())
        targets += openTarget
        texts += Text("Open Cashew", left, y + (row - open.lineHeight) / 2 - open.ascent(), open, openTarget)
        val label = if (config.cashewInstant) "Add now" else "Add expense"
        val submitTarget = Target(ID_SUBMIT, if (ready) label else "$label, enter an amount first", onTap = actions::submitExpense)
        submitTarget.bounds.set((left + cell * 1.5f).toInt(), y.toInt(), (right + dp(8)).toInt(), (y + row).toInt())
        targets += submitTarget
        texts += Text(label, right - submit.measureText(label), y + (row - submit.lineHeight) / 2 - submit.ascent(), submit, submitTarget)
    }

    private fun press(change: (Amount) -> Amount) {
        tick(HapticFeedbackConstants.KEYBOARD_TAP)
        actions.editDraft { it.copy(amount = change(it.amount)) }
    }

    override fun drawContent(canvas: Canvas) {
        canvas.drawColor(palette.background)
        val down = pressed
        if (down != null && down.id >= ID_KEY && down.id < ID_KEY + KEYS.length) {
            fill.color = palette.surface
            canvas.drawRect(down.bounds, fill)
        }
        canvas.drawText(amountHead, amountX, amountBaseline, amountPaint)
        val progress = if (rise.isRunning) rise.value.coerceIn(0f, 1f) else 0f
        val alpha = amountPaint.alpha
        amountPaint.alpha = (alpha * (1f - progress)).toInt()
        canvas.drawText(amountTail, amountTailX, amountBaseline + progress * dp(14), amountPaint)
        amountPaint.alpha = alpha
        fill.color = if (palette.isDark) palette.accent else palette.primary
        for (i in marks.indices) {
            val b = marks[i].bounds
            canvas.drawRect(b.left + dp(10), b.bottom - dp(8), b.right - dp(10), b.bottom - dp(6), fill)
        }
        for (i in texts.indices) {
            val text = texts[i]
            val dim = text.target != null && text.target === down && down.onTap != null
            if (dim) text.paint.alpha = 140
            canvas.drawText(text.text, text.x, text.baseline, text.paint)
            if (dim) text.paint.alpha = 255
        }
    }

    private companion object {
        const val KEYS = "123456789.0<"
        const val ID_AMOUNT = 1
        const val ID_TITLE = 2
        const val ID_SUBMIT = 3
        const val ID_OPEN = 4
        const val ID_STATUS = 5
        const val ID_SAVED = 6
        const val ID_NOT_SAVED = 7
        const val ID_MORE = 8
        const val MORE = "More"
        const val ID_KEY = 20
        const val ID_CATEGORY = 100
        const val ID_ACCOUNT = 200
        const val ID_PRESET = 300
    }
}
