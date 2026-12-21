package app.gitsync.ui

import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.gitsync.git.FileDoc
import app.gitsync.git.FileKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FileScreen(vm: AppViewModel, repoId: String?, doc: FileDoc, startEditing: Boolean) {
    val p = pal()
    val repoPath = vm.ui.collectAsState().value.repos.firstOrNull { it.id == repoId }?.path ?: return
    val name = doc.path.substringAfterLast('/')
    val markdown = name.endsWith(".md", ignoreCase = true)
    val hasPreview = doc.kind == FileKind.IMAGE || (markdown && doc.kind == FileKind.TEXT)
    val hasSource = doc.kind == FileKind.TEXT || (doc.kind == FileKind.IMAGE && doc.editable)

    var editing by remember(doc.path) { mutableStateOf(startEditing && doc.editable) }
    var source by remember(doc.path) { mutableStateOf(false) }
    var dirty by remember(doc.path, doc.stamp) { mutableStateOf(false) }
    val editor = remember(doc.path, doc.stamp) { EditorHandle() }
    var immersive by remember(doc.path) { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var finding by remember(doc.path) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun leaveEditor() {
        dirty = false; editing = false
    }

    fun save(overwrite: Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            val text = editor.read() ?: return@launch
            if (vm.saveFile(doc, text, overwrite)) leaveEditor() else confirmOverwrite = true
            saving = false
        }
    }

    fun back() {
        when {
            immersive -> immersive = false
            editing && dirty -> confirmDiscard = true
            editing -> leaveEditor()
            else -> vm.closeFile()
        }
    }
    BackHandler { back() }

    // the empty pointerInput stops taps falling through to the screen underneath
    Column(Modifier.fillMaxSize().background(p.bgApp).pointerInput(Unit) {}.statusBarsPadding()) {
        AnimatedVisibility(!immersive) {
        Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.AutoMirrored.Filled.ArrowBack, p.accent) { back() }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt(name, 16, FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    if (editing && dirty) Dot(p.warn, 7)
                }
                Txt(if (editing) doc.path else fmtSize(doc.size), 12, color = p.muted, mono = editing, maxLines = 1)
            }
            if (hasPreview && hasSource && !editing) {
                IconBtn(if (source) Icons.Default.Visibility else Icons.Default.Code) { source = !source }
            }
            if (editing) {
                IconBtn(Icons.AutoMirrored.Filled.Undo, if (editor.canUndo) p.text else p.muted.copy(alpha = .4f)) { editor.undo() }
                IconBtn(Icons.AutoMirrored.Filled.Redo, if (editor.canRedo) p.text else p.muted.copy(alpha = .4f)) { editor.redo() }
                IconBtn(Icons.Default.Search, if (finding) p.accent else p.muted) { finding = !finding; if (!finding) editor.clearFind() }
                ActionBtn("Save", null, filled = true, enabled = dirty && !saving) { save(false) }
                Spacer(Modifier.width(6.dp))
            } else if (doc.editable) {
                IconBtn(Icons.Default.Edit, p.accent) { editing = true }
            }
        }
        HorizontalDivider(color = p.border)
        }
        }

        val view = when {
            editing -> "edit"
            hasPreview && !source -> if (markdown) "markdown" else "image"
            doc.kind == FileKind.TEXT || source -> "source"
            else -> "none"
        }
        Crossfade(view, Modifier.weight(1f).fillMaxWidth(), label = "file") { v ->
            when (v) {
                "edit" -> EditorBody(doc, editor, finding) { dirty = true }
                "markdown" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                    ReadmeView(doc.text, repoPath, doc.path.substringBeforeLast('/', ""))
                }
                "image" -> if (name.endsWith(".svg", ignoreCase = true)) SvgView(repoPath, doc) else ImageViewer(repoPath, doc) { immersive = !immersive }
                "source" -> SourceView(doc)
                else -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Txt(if (doc.kind == FileKind.TOO_LARGE) "File too large to show" else "Binary file", 14, color = p.muted)
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = p.bgSurface,
            title = { Text("Discard changes?") },
            confirmButton = { TextButton({ confirmDiscard = false; leaveEditor() }) { Text("Discard", color = p.danger) } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
    if (confirmOverwrite) {
        AlertDialog(
            onDismissRequest = { confirmOverwrite = false },
            containerColor = p.bgSurface,
            title = { Text("File changed on disk") },
            text = { Text("Saving replaces the newer version.") },
            confirmButton = { TextButton({ confirmOverwrite = false; save(true) }) { Text("Overwrite", color = p.danger) } },
            dismissButton = { TextButton({ confirmOverwrite = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SourceView(doc: FileDoc) {
    val p = pal()
    // split and highlight off the main thread; big files would otherwise stall the transition
    val lines by produceState<List<Pair<String, AnnotatedString>>?>(null, doc.text, p.dark) {
        value = withContext(Dispatchers.Default) {
            // very long (minified) lines are split so text layout stays responsive
            val numbered = doc.text.removeSuffix("\n").split('\n').flatMapIndexed { i, l ->
                if (l.length <= 2000) listOf((i + 1).toString() to l)
                else l.chunked(2000).mapIndexed { j, part -> (if (j == 0) (i + 1).toString() else "") to part }
            }
            numbered.map { it.first }.zip(highlightLines(numbered.map { it.second }, langOf(doc.path), SyntaxColors(p.dark)))
        }
    }
    val shown = lines
    if (shown == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = p.accent) }
        return
    }
    val gutter = (shown.size.toString().length * 8 + 8).dp
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize().background(p.bgSurface), contentPadding = PaddingValues(vertical = 8.dp)) {
            itemsIndexed(shown) { _, (number, text) ->
                Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                    Text(number, Modifier.width(gutter).padding(end = 8.dp), color = p.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End, lineHeight = 18.sp)
                    Text(text, Modifier.weight(1f), color = p.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp)
                }
            }
        }
    }
}

/** Vector images go through WebView, which also gives pinch zoom. */
@Composable
private fun SvgView(repoPath: String, doc: FileDoc) {
    val p = pal()
    key(doc.path, doc.stamp, p.dark) {
        AndroidView(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            factory = { ctx ->
                WebView(ctx).apply {
                    // without this the page height follows the content and nothing can be centred
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(p.bgApp.toArgb())
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                            if (request.url.host == HOST) localFile(repoPath, request.url) else null
                    }
                    val src = doc.path.split('/').joinToString("/") { Uri.encode(it) }
                    val html = """<!doctype html><meta name="viewport" content="width=device-width, initial-scale=1">
<body style="margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center">
<img src="/$src" style="max-width:100%;height:auto">"""
                    loadDataWithBaseURL("https://$HOST/", html, "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorBody(doc: FileDoc, editor: EditorHandle, finding: Boolean, onChange: () -> Unit) {
    val p = pal()
    var q by remember { mutableStateOf("") }
    var r by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(false) }
    var whole by remember { mutableStateOf(false) }
    var regex by remember { mutableStateOf(false) }
    fun run() = editor.find(q, matchCase, whole, regex)
    val ending = if (doc.crlf) "CRLF" else "LF"

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        AnimatedVisibility(finding) {
            Column(Modifier.fillMaxWidth().background(p.bgSurface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Field(q, { q = it; run() }, "Find", Modifier.weight(1f))
                    Txt(if (q.isEmpty()) "" else "${editor.current} of ${editor.matches}", 12, color = p.muted)
                    IconBtn(Icons.Default.KeyboardArrowUp) { editor.step(false) }
                    IconBtn(Icons.Default.KeyboardArrowDown) { editor.step(true) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(r, { r = it }, "Replace", Modifier.weight(1f))
                    ActionBtn("Replace", enabled = editor.matches > 0) { editor.replaceCurrent(r) }
                    ActionBtn("All", enabled = editor.matches > 0) { editor.replaceAll(r) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable
                    fun toggle(label: String, on: Boolean, set: (Boolean) -> Unit) {
                        Box(
                            Modifier.clip(RoundedCornerShape(9.dp)).background(if (on) p.accent else p.bgRaised)
                                .clickable { set(!on); run() }.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) { Txt(label, 12, FontWeight.SemiBold, if (on) androidx.compose.ui.graphics.Color.White else p.text) }
                    }
                    toggle("Aa", matchCase) { matchCase = it }
                    toggle("Whole word", whole) { whole = it }
                    toggle(".*", regex) { regex = it }
                }
            }
            HorizontalDivider(color = p.border)
        }
        CodeEditor(doc.path, doc.text, editor, Modifier.weight(1f).fillMaxWidth(), onChange)
        Row(
            Modifier.fillMaxWidth().background(p.bgSurface).height(28.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Txt("Ln ${editor.line}, Col ${editor.col}", 11, color = p.muted)
            Txt(langName(doc.path), 11, color = p.muted)
            Txt("UTF-8", 11, color = p.muted)
            Txt(ending, 11, color = p.muted)
        }
        if (WindowInsets.isImeVisible) Row(
            Modifier.fillMaxWidth().background(p.bgSurface).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("⇥" to "    ", "(" to "(", ")" to ")", "{" to "{", "}" to "}", "[" to "[", "]" to "]", "\"" to "\"", "'" to "'", "=" to "=", ":" to ":", ";" to ";", "#" to "#", "/" to "/", "<" to "<", ">" to ">").forEach { (label, text) ->
                Box(
                    Modifier.defaultMinSize(minWidth = 38.dp).height(38.dp).clip(RoundedCornerShape(12.dp)).background(p.bgRaised)
                        .clickable { editor.insert(text) }.padding(horizontal = 6.dp),
                    Alignment.Center,
                ) { Txt(label, 15, FontWeight.SemiBold, mono = true) }
            }
        }
    }
}
