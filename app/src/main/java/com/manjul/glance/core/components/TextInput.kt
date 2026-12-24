package com.manjul.glance.core.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type

/** A native single-line field, so the keyboard, cursor, selection and TalkBack behave as users expect. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class TextInput(
    context: Context,
    imeAction: Int,
    private val onChange: (String) -> Unit,
    private val onSubmit: () -> Unit,
) : EditText(context) {
    private val inputMethods = context.getSystemService(InputMethodManager::class.java)
    private var quiet = false

    init {
        background = null
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        // Launcher typing should not teach the keyboard or cover the screen in landscape.
        imeOptions = imeAction or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        setPadding(0, 0, 0, 0)
        includeFontPadding = false
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                if (!quiet) onChange(s.toString())
            }
        })
        setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == android.view.KeyEvent.ACTION_DOWN) onSubmit()
            true
        }
    }

    fun style(type: Type, palette: Palette, sizeSp: Float) {
        val paint = type.paint(sizeSp, 500, palette.primary)
        typeface = paint.typeface
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, paint.textSize)
        setTextColor(palette.primary)
        setHintTextColor(palette.secondary)
        highlightColor = (palette.accent and 0x00FFFFFF) or 0x55000000
        textCursorDrawable = GradientDrawable().apply {
            setColor(if (palette.isDark) palette.accent else palette.primary)
            setSize((2 * resources.displayMetrics.density).toInt(), 0)
        }
    }

    fun setTextQuietly(value: String) {
        quiet = true
        setText(value)
        setSelection(length())
        quiet = false
    }

    fun openKeyboard() {
        requestFocus()
        post { inputMethods.showSoftInput(this, 0) }
    }

    fun closeKeyboard() {
        inputMethods.hideSoftInputFromWindow(windowToken, 0)
        clearFocus()
    }
}
