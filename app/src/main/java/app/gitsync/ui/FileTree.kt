package app.gitsync.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.RepoEntry
import app.gitsync.git.isImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

private data class Node(val path: String, val name: String, val isDir: Boolean, val depth: Int)

class TreeState {
    var expanded by mutableStateOf(emptySet<String>())
    var query by mutableStateOf("")
    val list = LazyListState()
}

@Composable
fun rememberTreeState(repoId: String) = remember(repoId) { TreeState() }

private fun children(root: String, dir: String): List<File> =
    File(root, dir).listFiles().orEmpty().filter { it.name != ".git" }
        .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))

private fun visible(root: String, expanded: Set<String>): List<Node> {
    val out = ArrayList<Node>()
    fun walk(dir: String, depth: Int) {
        for (f in children(root, dir)) {
            val path = if (dir.isEmpty()) f.name else "$dir/${f.name}"
            out += Node(path, f.name, f.isDirectory, depth)
            if (f.isDirectory && path in expanded) walk(path, depth + 1)
        }
    }
    walk("", 0)
    return out
}

/** Plain text matches anywhere in the path; * and ? work as wildcards on the file name. */
private suspend fun search(root: String, query: String): List<Node> = withContext(Dispatchers.IO) {
    val q = query.trim()
    val glob = if ('*' in q || '?' in q)
        Regex(q.map { if (it == '*') ".*" else if (it == '?') "." else Regex.escape(it.toString()) }.joinToString(""), RegexOption.IGNORE_CASE)
    else null
    val base = File(root)
    val out = ArrayList<Node>()
    for (f in base.walkTopDown().onEnter { it.name != ".git" && it.name != "node_modules" }) {
        ensureActive()
        if (!f.isFile) continue
        val rel = f.relativeTo(base).path
        if (glob?.matches(f.name) ?: rel.contains(q, ignoreCase = true)) {
            out += Node(rel, rel, false, 0)
            if (out.size >= 200) break
        }
    }
    out
}

private fun fileColor(name: String, fallback: Color): Color = when (name.substringAfterLast('.').lowercase()) {
    "ts", "tsx", "js", "jsx", "mjs" -> Color(0xFF22B8CF)
    "css", "scss", "md" -> Color(0xFF4DABF7)
    "kt", "kts" -> Color(0xFFB197FC)
    "json", "yml", "yaml", "toml" -> Color(0xFFF0B429)
    "py" -> Color(0xFF69B36C)
    "html", "xml", "svg", "gitignore", "rs", "java" -> Color(0xFFF76707)
    else -> fallback
}

/** GitLab-style tree that slides in from the left. Drawn in-window so the back gesture closes it. */
@Composable
fun FileTreeDrawer(vm: AppViewModel, e: RepoEntry, current: String, state: TreeState, open: Boolean, onClose: () -> Unit) {
    val p = pal()
    val focus = LocalFocusManager.current
    fun close() { focus.clearFocus(); onClose() }
    if (open) BackHandler { close() }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(interactionSource = null, indication = null) { close() })
        }
        AnimatedVisibility(open, enter = slideInHorizontally(tween(220)) { -it }, exit = slideOutHorizontally(tween(180)) { -it }) {
            Column(
                Modifier.fillMaxHeight().fillMaxWidth(0.84f).background(p.bgSurface)
                    .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                    .statusBarsPadding().navigationBarsPadding().imePadding(),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.AccountTree, null, Modifier.size(20.dp), tint = p.text)
                    Txt("Files", 20, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (state.expanded.isNotEmpty()) IconBtn(Icons.Default.UnfoldLess) { state.expanded = emptySet() }
                }
                Field(state.query, { state.query = it }, "Search files", Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                Spacer(Modifier.height(8.dp))

                val searching = state.query.isNotBlank()
                val nodes by produceState<List<Node>?>(null, e.path, state.expanded, state.query) {
                    value = if (searching) search(e.path, state.query)
                    else withContext(Dispatchers.IO) { visible(e.path, state.expanded) }
                }
                LazyColumn(Modifier.fillMaxSize(), state = state.list, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    if (searching && nodes?.isEmpty() == true) item { Txt("No matches", 13, color = p.muted, modifier = Modifier.padding(8.dp)) }
                    items(nodes.orEmpty(), key = { it.path }) { n ->
                        val expanded = n.path in state.expanded
                        val selected = n.isDir && n.path == current
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (selected) p.accent.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable {
                                    if (n.isDir) {
                                        state.expanded = if (expanded) state.expanded - n.path else state.expanded + n.path
                                        if (!expanded) vm.showFolder(n.path)
                                    } else {
                                        vm.openPath(n.path); close()
                                    }
                                }
                                .drawBehind {
                                    // one guide line per ancestor folder
                                    for (i in 0 until n.depth) {
                                        val x = (17 + i * 18).dp.toPx()
                                        drawLine(p.borderStrong, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                                    }
                                }
                                .padding(start = (8 + n.depth * 18).dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (n.isDir) {
                                Icon(if (expanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = p.muted)
                                Icon(if (expanded) Icons.Default.FolderOpen else Icons.Default.Folder, null, Modifier.size(18.dp), tint = p.muted)
                            } else {
                                Icon(
                                    if (isImage(n.name)) Icons.Default.Image else Icons.Default.Description, null,
                                    Modifier.size(18.dp), tint = fileColor(n.name, p.muted),
                                )
                            }
                            Txt(n.name, 14, if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = if (searching) 2 else 1)
                        }
                    }
                }
            }
        }
    }
}
