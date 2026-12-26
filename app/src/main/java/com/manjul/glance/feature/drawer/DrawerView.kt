package com.manjul.glance.feature.drawer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import com.manjul.glance.core.components.TextInput
import com.manjul.glance.core.diagnostics.Diagnostics
import com.manjul.glance.core.rendering.Target
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type
import com.manjul.glance.integration.launcher.AppKey

/** Search field above the application list. */
@SuppressLint("ViewConstructor")
class DrawerView(context: Context, private val type: Type, private val actions: Actions) : ViewGroup(context) {
    interface Actions {
        fun launchApp(entry: AppEntry, target: Target?)
        fun showAppMenu(entry: AppEntry)
    }

    private val list = AppListView(context, type, ::open, actions::showAppMenu) { search.closeKeyboard() }
    private val search: TextInput = TextInput(context, EditorInfo.IME_ACTION_GO, ::onQuery, ::onSubmit)
    private val insets = Rect()
    private var index: AppIndex? = null
    private var recent: List<AppKey> = emptyList()
    private var config = GlanceConfig()
    private var results: List<AppEntry> = emptyList()
    private var picker: ((AppEntry) -> Unit)? = null

    val isAtTop: Boolean get() = list.isAtTop
    val hasQuery: Boolean get() = search.length() > 0

    init {
        search.hint = HINT
        addView(list)
        addView(search)
    }

    fun show(config: GlanceConfig, palette: Palette, index: AppIndex?, recent: List<AppKey>) {
        this.config = config
        this.recent = recent
        setBackgroundColor(palette.background)
        search.style(type, palette, 26f)
        list.style(config, palette)
        if (index !== this.index) {
            this.index = index
            refresh(keepPosition = true)
        }
        requestLayout()
    }

    fun setInsets(left: Int, top: Int, right: Int, bottom: Int) {
        if (insets.left == left && insets.top == top && insets.right == right && insets.bottom == bottom) return
        insets.set(left, top, right, bottom)
        list.setInsets(left, 0, right, bottom)
        requestLayout()
    }

    /** The next chosen application goes to [onPick] instead of being launched. */
    fun pick(prompt: String, onPick: (AppEntry) -> Unit) {
        picker = onPick
        search.hint = prompt
    }

    fun focusSearch() = search.openKeyboard()

    fun closeKeyboard() = search.closeKeyboard()

    /** Returns true if there was a query to clear. */
    fun clearQuery(): Boolean {
        if (search.length() == 0) return false
        search.setText("")
        return true
    }

    fun onClosed() {
        picker = null
        search.hint = HINT
        search.closeKeyboard()
        if (search.length() > 0) {
            search.setTextQuietly("")
            refresh(keepPosition = false)
        }
        list.scrollToTop()
    }

    private fun onQuery(query: String) {
        refresh(keepPosition = false)
        if (config.autoLaunchSingleResult && picker == null && query.isNotBlank() && results.size == 1) {
            open(results[0], null)
        }
    }

    private fun onSubmit() {
        if (search.text.isNotBlank()) results.firstOrNull()?.let { open(it, null) }
    }

    private fun open(entry: AppEntry, target: Target?) {
        val pick = picker
        if (pick != null) pick(entry) else actions.launchApp(entry, target)
    }

    private fun refresh(keepPosition: Boolean) {
        val query = search.text.toString()
        results = Diagnostics.time("search") { index?.search(query, recent, withExtras = picker == null).orEmpty() }
        list.show(results, query.isNotBlank(), keepPosition)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val margin = dp(MARGIN_DP)
        search.measure(
            MeasureSpec.makeMeasureSpec(width - insets.left - insets.right - margin * 2, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(maxOf(dp(56), search.lineHeight + dp(16)), MeasureSpec.EXACTLY),
        )
        list.measure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(maxOf(0, height - listTop()), MeasureSpec.EXACTLY),
        )
    }

    private fun listTop() = insets.top + dp(16) + search.measuredHeight + dp(8)

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = insets.left + dp(MARGIN_DP)
        val top = insets.top + dp(16)
        search.layout(left, top, left + search.measuredWidth, top + search.measuredHeight)
        list.layout(0, listTop(), r - l, listTop() + list.measuredHeight)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val HINT = "Search"
        const val MARGIN_DP = 28
    }
}
