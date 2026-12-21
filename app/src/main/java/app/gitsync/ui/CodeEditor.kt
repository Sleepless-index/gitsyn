package app.gitsync.ui

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ScrollView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView

fun langName(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
    "py" -> "Python"; "kt", "kts" -> "Kotlin"; "java" -> "Java"; "js", "mjs", "cjs", "jsx" -> "JavaScript"
    "ts", "tsx" -> "TypeScript"; "json", "json5" -> "JSON"; "md" -> "Markdown"; "yml", "yaml" -> "YAML"
    "xml", "svg" -> "XML"; "html", "htm" -> "HTML"; "css", "scss" -> "CSS"; "sh", "bash" -> "Shell"
    "rs" -> "Rust"; "go" -> "Go"; "toml" -> "TOML"; "c", "h" -> "C"; "cpp", "hpp", "cc" -> "C++"
    "swift" -> "Swift"; "php" -> "PHP"; "rb" -> "Ruby"; "gradle" -> "Gradle"
    else -> "Plain text"
}

/** The screen reads and drives the editor through this, and watches its state. */
class EditorHandle {
    internal var view: CodeView? = null
    var line by mutableIntStateOf(1)
    var col by mutableIntStateOf(1)
    var canUndo by mutableStateOf(false)
    var canRedo by mutableStateOf(false)
    var matches by mutableIntStateOf(0)
    var current by mutableIntStateOf(0)

    fun read(): String? = view?.edit?.text?.toString()
    fun undo() { view?.undo() }
    fun redo() { view?.redo() }
    fun insert(text: String) { view?.insert(text) }
    fun find(q: String, matchCase: Boolean, whole: Boolean, regex: Boolean) { view?.find(q, matchCase, whole, regex) }
    fun step(forward: Boolean) { view?.step(forward) }
    fun replaceCurrent(r: String) { view?.replaceCurrent(r) }
    fun replaceAll(r: String) { view?.replaceAll(r) }
    fun clearFind() { view?.find("", false, false, false) }
}

private class SyntaxSpan(color: Int) : ForegroundColorSpan(color)
private class MatchSpan(color: Int) : BackgroundColorSpan(color)

private class Op(val start: Int, val old: String, var new: String, val time: Long)

/** An EditText that draws line numbers in its left padding and tints the cursor line. */
private class NumEdit(context: android.content.Context) : EditText(context) {
    var starts = intArrayOf(0)
    // The EditText constructor already calls onSelectionChanged, before this class's own fields exist,
    // so this must be nullable and read with ?. (a non-null default is still null at that point and crashes).
    var onSelection: ((Int) -> Unit)? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT; typeface = Typeface.MONOSPACE }
    var numColor = 0
    var lineColor = 0
    var gutter = 0f

    fun rebuild() {
        val t = text
        var n = 1
        for (i in 0 until t.length) if (t[i] == '\n') n++
        val a = IntArray(n)
        var k = 1
        for (i in 0 until t.length) if (t[i] == '\n') a[k++] = i + 1
        starts = a
    }

    fun lineOf(offset: Int): Int {
        var lo = 0; var hi = starts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (starts[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        onSelection?.invoke(selStart)
    }

    override fun onDraw(canvas: Canvas) {
        val l = layout
        if (l != null) {
            val clip = canvas.clipBounds
            val first = l.getLineForVertical(clip.top.coerceAtLeast(0))
            val last = l.getLineForVertical(clip.bottom.coerceAtLeast(0))
            val cursorLine = l.getLineForOffset(selectionStart.coerceAtLeast(0))
            paint.color = lineColor
            canvas.drawRect(0f, l.getLineTop(cursorLine).toFloat() + totalPaddingTop, width.toFloat(), l.getLineBottom(cursorLine).toFloat() + totalPaddingTop, paint)
            paint.textSize = textSize * 0.92f
            paint.color = numColor
            for (i in first..last) {
                val start = l.getLineStart(i)
                if (start == 0 || text[start - 1] == '\n') {
                    canvas.drawText((lineOf(start) + 1).toString(), gutter - paddingLeftDp, (l.getLineBaseline(i) + totalPaddingTop).toFloat(), paint)
                }
            }
        }
        super.onDraw(canvas)
    }

    private val paddingLeftDp get() = 8 * resources.displayMetrics.density
}

/**
 * A platform EditText inside a ScrollView. It re-lays out only the edited paragraph and flings
 * smoothly, and highlighting is limited to the lines around the viewport.
 */
@SuppressLint("ViewConstructor")
internal class CodeView(
    context: android.content.Context, path: String, initial: String,
    private val colors: SyntaxColors, textColor: Int, cursor: Int, numColor: Int, lineColor: Int,
    private val handle: EditorHandle, private val changed: () -> Unit,
) : ScrollView(context) {
    private val lang = langOf(path)
    private val highlight = Runnable { applyHighlight() }
    private val input = NumEdit(context)
    val edit: EditText get() = input

    private val undoStack = ArrayList<Op>()
    private val redoStack = ArrayList<Op>()
    private var applying = false
    private var pendingOld = ""
    private var ranges: List<IntRange> = emptyList()
    private var idx = 0

    init {
        val density = resources.displayMetrics.density
        val pad = (12 * density).toInt()
        val gutter = 46 * density
        input.apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(textColor)
            if (android.os.Build.VERSION.SDK_INT >= 29) textCursorDrawable?.setTint(cursor)
            background = null
            gravity = Gravity.TOP or Gravity.START
            setPadding(gutter.toInt() + pad / 3, pad, pad, pad)
            this.gutter = gutter
            this.numColor = numColor
            this.lineColor = lineColor
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
            hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            isSaveEnabled = false
            setText(initial)
            rebuild()
            onSelection = { updatePos(it) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                    if (!applying) pendingOld = s.subSequence(start, start + count).toString()
                }
                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                    if (applying) return
                    record(Op(start, pendingOld, s.subSequence(start, start + count).toString(), System.currentTimeMillis()))
                }
                override fun afterTextChanged(e: Editable?) {
                    rebuild()
                    updatePos(selectionStart)
                    changed()
                    schedule(200)
                }
            })
        }
        isFillViewport = true
        addView(input, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setOnScrollChangeListener { _, _, _, _, _ -> schedule(80) }
        schedule(0)
    }

    private fun updatePos(offset: Int) {
        val o = offset.coerceAtLeast(0)
        val l = input.lineOf(o)
        handle.line = l + 1
        handle.col = o - input.starts[l] + 1
    }

    private fun flags() {
        handle.canUndo = undoStack.isNotEmpty()
        handle.canRedo = redoStack.isNotEmpty()
    }

    private fun record(op: Op) {
        redoStack.clear()
        val last = undoStack.lastOrNull()
        if (last != null && op.time - last.time < 900 && last.old.isEmpty() && op.old.isEmpty() &&
            last.start + last.new.length == op.start && '\n' !in op.new && op.new.length <= 1) {
            last.new += op.new
            undoStack[undoStack.lastIndex] = Op(last.start, "", last.new, op.time)
        } else {
            undoStack += op
            if (undoStack.size > 500) undoStack.removeAt(0)
        }
        flags()
    }

    private fun swap(from: Op, undo: Boolean) {
        val e = input.text
        applying = true
        if (undo) {
            e.replace(from.start, from.start + from.new.length, from.old)
            input.setSelection((from.start + from.old.length).coerceAtMost(e.length))
        } else {
            e.replace(from.start, from.start + from.old.length, from.new)
            input.setSelection((from.start + from.new.length).coerceAtMost(e.length))
        }
        applying = false
        input.bringPointIntoView(input.selectionStart.coerceAtLeast(0))
        flags()
    }

    fun undo() {
        val op = undoStack.removeLastOrNull() ?: return
        redoStack += op
        swap(op, true)
    }

    fun redo() {
        val op = redoStack.removeLastOrNull() ?: return
        undoStack += op
        swap(op, false)
    }

    fun insert(text: String) {
        val e = input.text
        val a = input.selectionStart.coerceAtLeast(0)
        val b = input.selectionEnd.coerceAtLeast(a)
        e.replace(a, b, text)
        input.setSelection((a + text.length).coerceAtMost(e.length))
    }

    // ---- find and replace ----

    private var query: Regex? = null

    fun find(q: String, matchCase: Boolean, whole: Boolean, regex: Boolean) {
        clearMarks()
        if (q.isEmpty()) { ranges = emptyList(); handle.matches = 0; handle.current = 0; query = null; return }
        val body = if (regex) q else Regex.escape(q)
        val rx = runCatching {
            Regex(if (whole) "\\b(?:$body)\\b" else body, if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE))
        }.getOrNull()
        query = rx
        ranges = if (rx == null) emptyList() else rx.findAll(input.text).filter { it.value.isNotEmpty() }.take(5000).map { it.range }.toList()
        val from = input.selectionStart.coerceAtLeast(0)
        idx = ranges.indexOfFirst { it.first >= from }.let { if (it < 0) 0 else it }
        handle.matches = ranges.size
        mark(scroll = true)
    }

    fun step(forward: Boolean) {
        if (ranges.isEmpty()) return
        idx = (idx + if (forward) 1 else ranges.size - 1) % ranges.size
        mark(scroll = true)
    }

    private fun clearMarks() {
        val e = input.text
        e.getSpans(0, e.length, MatchSpan::class.java).forEach { e.removeSpan(it) }
    }

    private fun mark(scroll: Boolean) {
        clearMarks()
        val e = input.text
        handle.current = if (ranges.isEmpty()) 0 else idx + 1
        ranges.take(400).forEachIndexed { i, r ->
            if (r.last + 1 <= e.length) e.setSpan(MatchSpan(if (i == idx) 0xFF8A6A1F.toInt() else 0x554A3B12), r.first, r.last + 1, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (ranges.isNotEmpty() && idx in ranges.indices) {
            val r = ranges[idx]
            if (r.last + 1 <= e.length) {
                input.setSelection(r.first)
                if (scroll) input.layout?.let { l ->
                    val y = l.getLineTop(l.getLineForOffset(r.first)) + input.totalPaddingTop
                    smoothScrollTo(0, (y - height / 3).coerceAtLeast(0))
                }
            }
        }
    }

    fun replaceCurrent(r: String) {
        if (ranges.isEmpty() || idx !in ranges.indices) return
        val rg = ranges[idx]
        val e = input.text
        e.replace(rg.first, rg.last + 1, r)
        input.setSelection((rg.first + r.length).coerceAtMost(e.length))
        refind()
    }

    fun replaceAll(r: String) {
        val rx = query ?: return
        if (ranges.isEmpty()) return
        val e = input.text
        val out = rx.replace(e.toString()) { r }
        e.replace(0, e.length, out)
        input.setSelection(0)
        refind()
    }

    private fun refind() {
        val rx = query ?: return
        ranges = rx.findAll(input.text).filter { it.value.isNotEmpty() }.take(5000).map { it.range }.toList()
        val from = input.selectionStart.coerceAtLeast(0)
        idx = ranges.indexOfFirst { it.first >= from }.let { if (it < 0) 0 else it }
        handle.matches = ranges.size
        mark(scroll = true)
    }

    private fun schedule(delay: Long) {
        removeCallbacks(highlight)
        postDelayed(highlight, delay)
    }

    private fun applyHighlight() {
        if (lang == Lang.PLAIN) return
        val layout = input.layout ?: return schedule(50)
        val screen = height.coerceAtLeast(1)
        val first = layout.getLineForVertical((scrollY - screen).coerceAtLeast(0))
        val last = layout.getLineForVertical(scrollY + screen * 2)
        val editable = input.text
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
        if (h < oldh) post { input.bringPointIntoView(input.selectionStart.coerceAtLeast(0)) }
        schedule(0)
    }
}

@Composable
fun CodeEditor(path: String, initial: String, handle: EditorHandle, modifier: Modifier = Modifier.fillMaxSize(), onChange: () -> Unit) {
    val p = pal()
    AndroidView(
        // platform views draw past their bounds unless clipped, which put scrolled text over the header
        modifier = modifier.background(p.bgApp).clipToBounds(),
        factory = { ctx ->
            CodeView(
                ctx, path, initial, SyntaxColors(p.dark), p.text.toArgb(), p.accent.toArgb(),
                Color(0xFF5A5A60).toArgb(), p.bgSurface.toArgb(), handle, onChange,
            ).also { handle.view = it }
        },
    )
}
