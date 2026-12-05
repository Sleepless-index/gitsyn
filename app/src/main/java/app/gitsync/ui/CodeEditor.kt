package app.gitsync.ui

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ScrollView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView

/** Lets the screen pull the text out only when saving, instead of copying it on every keystroke. */
class EditorHandle {
    internal var view: EditText? = null
    fun read(): String? = view?.text?.toString()
}

private class SyntaxSpan(color: Int) : ForegroundColorSpan(color)

/**
 * A platform EditText inside a ScrollView. It re-lays out only the edited paragraph and flings
 * smoothly, and highlighting is limited to the lines around the viewport.
 */
@SuppressLint("ViewConstructor")
private class CodeView(
    context: android.content.Context, path: String, initial: String,
    private val colors: SyntaxColors, textColor: Int, cursor: Int, private val changed: () -> Unit,
) : ScrollView(context) {
    private val lang = langOf(path)
    private val highlight = Runnable { applyHighlight() }
    val edit = EditText(context)

    init {
        val pad = (12 * resources.displayMetrics.density).toInt()
        edit.apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(textColor)
            if (android.os.Build.VERSION.SDK_INT >= 29) textCursorDrawable?.setTint(cursor)
            background = null
            gravity = Gravity.TOP or Gravity.START
            setPadding(pad, pad, pad, pad)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
            hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            isSaveEnabled = false
            setText(initial)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    changed()
                    schedule(200)
                }
            })
        }
        isFillViewport = true
        addView(edit, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setOnScrollChangeListener { _, _, _, _, _ -> schedule(80) }
        schedule(0)
    }

    private fun schedule(delay: Long) {
        removeCallbacks(highlight)
        postDelayed(highlight, delay)
    }

    private fun applyHighlight() {
        if (lang == Lang.PLAIN) return
        val layout = edit.layout ?: return schedule(50)
        val screen = height.coerceAtLeast(1)
        val first = layout.getLineForVertical((scrollY - screen).coerceAtLeast(0))
        val last = layout.getLineForVertical(scrollY + screen * 2)
        val editable = edit.text
        val from = layout.getLineStart(first)
        val to = layout.getLineEnd(last).coerceAtMost(editable.length)
        editable.getSpans(0, editable.length, SyntaxSpan::class.java).forEach { editable.removeSpan(it) }
        scanRange(editable.toString(), lang, colors, from, to) { token, a, b ->
            editable.setSpan(SyntaxSpan(colors.color(token).toArgb()), a, b, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // keep the cursor in view when the keyboard opens
        if (h < oldh) post { edit.bringPointIntoView(edit.selectionStart.coerceAtLeast(0)) }
        schedule(0)
    }
}

@Composable
fun CodeEditor(path: String, initial: String, handle: EditorHandle, onChange: () -> Unit) {
    val p = pal()
    AndroidView(
        // platform views draw past their bounds unless clipped, which put scrolled text over the header
        modifier = Modifier.fillMaxSize().background(p.bgSurface).navigationBarsPadding().imePadding().clipToBounds(),
        factory = { ctx ->
            CodeView(ctx, path, initial, SyntaxColors(p.dark), p.text.toArgb(), p.accent.toArgb(), onChange)
                .also { handle.view = it.edit }
        },
    )
}
