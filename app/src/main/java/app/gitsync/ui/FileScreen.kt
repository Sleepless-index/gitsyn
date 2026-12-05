package app.gitsync.ui

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.gitsync.git.FileDoc
import app.gitsync.git.FileKind
import kotlinx.coroutines.launch

/** Highlighting every keystroke gets sluggish beyond this. */
private const val HIGHLIGHT_EDIT_LIMIT = 40_000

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
    var value by remember(doc.path, doc.stamp) { mutableStateOf(TextFieldValue(doc.text)) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dirty = editing && value.text != doc.text

    fun leaveEditor() {
        value = TextFieldValue(doc.text); editing = false
    }

    fun save(overwrite: Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            if (vm.saveFile(doc, value.text, overwrite)) editing = false else confirmOverwrite = true
            saving = false
        }
    }

    fun back() {
        when {
            dirty -> confirmDiscard = true
            editing -> leaveEditor()
            else -> vm.closeFile()
        }
    }
    BackHandler { back() }

    // the empty pointerInput stops taps falling through to the screen underneath
    Column(Modifier.fillMaxSize().background(p.bgApp).pointerInput(Unit) {}.statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.AutoMirrored.Filled.ArrowBack, p.accent) { back() }
            Column(Modifier.weight(1f)) {
                Txt(name, 16, FontWeight.Bold, maxLines = 1)
                Txt(fmtSize(doc.size), 12, color = p.muted, maxLines = 1)
            }
            if (hasPreview && hasSource && !editing) {
                IconBtn(if (source) Icons.Default.Visibility else Icons.Default.Code) { source = !source }
            }
            if (editing) {
                ActionBtn("Save", Icons.Default.Check, filled = true, enabled = dirty && !saving) { save(false) }
                Spacer(Modifier.width(6.dp))
            } else if (doc.editable) {
                IconBtn(Icons.Default.Edit, p.accent) { editing = true }
            }
        }
        HorizontalDivider(color = p.border)

        val view = when {
            editing -> "edit"
            hasPreview && !source -> if (markdown) "markdown" else "image"
            doc.kind == FileKind.TEXT || source -> "source"
            else -> "none"
        }
        Crossfade(view, Modifier.weight(1f).fillMaxWidth(), label = "file") { v ->
            when (v) {
                "edit" -> Editor(doc.path, value) { value = it }
                "markdown" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                    ReadmeView(doc.text, repoPath, doc.path.substringBeforeLast('/', ""))
                }
                "image" -> ImageView(repoPath, doc)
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
    val lines = remember(doc.text, p.dark) {
        // very long (minified) lines are split so text layout stays responsive
        val numbered = doc.text.removeSuffix("\n").split('\n').flatMapIndexed { i, l ->
            if (l.length <= 2000) listOf((i + 1).toString() to l)
            else l.chunked(2000).mapIndexed { j, part -> (if (j == 0) (i + 1).toString() else "") to part }
        }
        numbered.map { it.first }.zip(highlightLines(numbered.map { it.second }, langOf(doc.path), SyntaxColors(p.dark)))
    }
    val gutter = (lines.size.toString().length * 8 + 8).dp
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize().background(p.bgSurface), contentPadding = PaddingValues(vertical = 8.dp)) {
            itemsIndexed(lines) { _, (number, text) ->
                Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                    Text(number, Modifier.width(gutter).padding(end = 8.dp), color = p.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End, lineHeight = 18.sp)
                    Text(text, Modifier.weight(1f), color = p.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun Editor(path: String, value: TextFieldValue, onChange: (TextFieldValue) -> Unit) {
    val p = pal()
    val highlight = remember(path, p.dark) {
        val lang = langOf(path)
        val colors = SyntaxColors(p.dark)
        VisualTransformation { s ->
            TransformedText(if (s.length > HIGHLIGHT_EDIT_LIMIT) s else highlightText(s.text, lang, colors), OffsetMapping.Identity)
        }
    }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxSize().background(p.bgSurface).navigationBarsPadding().imePadding().padding(12.dp),
        textStyle = TextStyle(color = p.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace, lineHeight = 19.sp),
        cursorBrush = SolidColor(p.accent),
        visualTransformation = highlight,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
    )
}

/** WebView handles every format here (including GIF and SVG) and gives pinch zoom. */
@Composable
private fun ImageView(repoPath: String, doc: FileDoc) {
    val p = pal()
    key(doc.path, doc.stamp, p.dark) {
        AndroidView(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            factory = { ctx ->
                WebView(ctx).apply {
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
