package app.gitsync.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.gitsync.data.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(vm: AppViewModel, ui: UiState, d: DetailState, openSheet: (SheetKind) -> Unit) {
    val p = pal()
    val e = ui.repos.firstOrNull { it.id == d.repoId }
    if (e == null) {
        Box(Modifier.fillMaxSize().background(p.bgApp))
        return
    }
    val st = ui.statuses[e.id] ?: RepoStatus()
    val busy = e.id in ui.busy
    val commit = d.commit
    var tree by remember(e.id) { mutableStateOf(false) }
    val treeState = rememberTreeState(e.id)

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(p.bgApp).pointerInput(Unit) {}.statusBarsPadding()) {
        // header
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.AutoMirrored.Filled.ArrowBack, p.accent) { vm.back() }
            Column(Modifier.weight(1f)) {
                Txt(
                    if (commit != null) "Commit ${commit.commit.shortSha}" else "${e.owner.ifBlank { "local" }}/${e.name}",
                    16, FontWeight.Bold, maxLines = 1,
                )
                if (commit == null) Row(
                    Modifier.clip(RoundedCornerShape(9.dp)).clickable { openSheet(SheetKind.Branch(e.id)) }.padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Default.CallSplit, null, Modifier.size(14.dp), tint = p.muted)
                    Txt(e.branch, 12, color = p.muted, mono = true, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(14.dp), tint = p.muted)
                }
            }
            if (busy) {
                Box(Modifier.size(44.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent) }
            } else IconBtn(Icons.Default.Sync) { vm.sync(e.id) }
            IconBtn(Icons.Default.Settings) { openSheet(SheetKind.Settings(e.id)) }
        }
        HorizontalDivider(color = p.border)

        if (commit == null) {
            Row(Modifier.fillMaxWidth().background(p.bgSurface)) {
                listOf("Files", "Commits", "Changes", "Console").forEachIndexed { i, label ->
                    val sel = d.tab == i
                    Column(
                        Modifier.weight(1f).height(44.dp).clickable { vm.setTab(i) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Spacer(Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Txt(label, 13, FontWeight.SemiBold, if (sel) p.text else p.muted)
                            if (i == 2 && d.changes.isNotEmpty()) Box(Modifier.clip(RoundedCornerShape(9.dp)).background(p.accent).padding(horizontal = 6.dp)) {
                                Txt("${d.changes.size}", 11, FontWeight.Bold, Color.White)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (sel) p.accent else Color.Transparent))
                    }
                }
            }
            HorizontalDivider(color = p.border)
        }

        val density = LocalDensity.current.density
        AnimatedContent(
            targetState = d,
            modifier = Modifier.weight(1f),
            contentKey = { Triple(it.commit?.commit?.sha, it.tab, it.sub) },
            transitionSpec = {
                fun depth(s: DetailState) = (if (s.commit != null) 1000 else 0) +
                    s.sub.split('/').count { it.isNotEmpty() }
                // switching tabs and going into a folder or commit move differently, as in DropSauce
                if (initialState.tab != targetState.tab && initialState.commit == null && targetState.commit == null) {
                    tabSwitch(targetState.tab > initialState.tab, density)
                } else {
                    val forward = depth(targetState) >= depth(initialState)
                    pageEnter(forward, density) togetherWith pageExit(forward, density)
                }
            },
            label = "detail",
        ) { s ->
            Box(Modifier.fillMaxSize()) {
                val shown = s.commit
                when {
                    shown != null -> CommitDetailView(vm, shown) { openSheet(SheetKind.Commit(e.id, shown.commit.sha)) }
                    s.tab == 0 -> FilesTab(vm, e, st, s, { tree = true }, openSheet)
                    s.tab == 1 -> CommitsTab(vm, s)
                    s.tab == 2 -> ChangesTab(vm, e, s, busy, openSheet)
                    else -> ConsoleTab(vm, s, busy)
                }
            }
        }
        // the console has its own input at the bottom, and the keyboard needs the room
        AnimatedVisibility(commit == null && d.tab != 3 && !WindowInsets.isImeVisible) {
            Dock(
                st, busy,
                onPull = { vm.pull(e.id) }, onPullOptions = { openSheet(SheetKind.Pull(e.id)) },
                onPush = { vm.push(e.id, false) }, onPushOptions = { openSheet(SheetKind.Push(e.id)) },
            )
        }
    }
    FileTreeDrawer(vm, e, d.sub, treeState, tree) { tree = false }
    }
}

// ---------------- Dock ----------------

@Composable
private fun Dock(
    st: RepoStatus, busy: Boolean,
    onPull: () -> Unit, onPullOptions: () -> Unit,
    onPush: () -> Unit, onPushOptions: () -> Unit,
) {
    val p = pal()
    // highlight whichever action the branch is waiting for
    val pushFirst = st.ahead > 0 && st.behind == 0
    Column(Modifier.fillMaxWidth().background(p.bgSurface)) {
        HorizontalDivider(color = p.border)
        Row(
            Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DockButton("Pull", Icons.Default.CloudDownload, !busy, Modifier.weight(1f), !pushFirst, st.behind, onPull, onPullOptions)
            DockButton("Push", Icons.Default.CloudUpload, !busy, Modifier.weight(1f), pushFirst, st.ahead, onPush, onPushOptions)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockButton(
    label: String, icon: ImageVector, enabled: Boolean, modifier: Modifier,
    filled: Boolean = false, count: Int = 0,
    onClick: () -> Unit, onLongClick: (() -> Unit)? = null,
) {
    val p = pal()
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(14.dp)
    val fg = if (filled) Color.White else p.text
    Row(
        modifier.height(46.dp).alpha(if (enabled) 1f else 0.45f).clip(shape)
            .background(if (filled) p.accent else p.bgRaised)
            .border(1.dp, if (filled) p.accent else p.border, shape)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick?.let { open -> { haptics.performHapticFeedback(HapticFeedbackType.LongPress); open() } },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = fg)
        Txt(label, 13, FontWeight.SemiBold, fg, maxLines = 1)
        if (count > 0) Box(
            Modifier.clip(RoundedCornerShape(10.dp)).background(if (filled) Color.White else p.accent)
                .padding(horizontal = 6.dp, vertical = 1.dp)
        ) { Txt("$count", 11, FontWeight.Bold, if (filled) p.accent else Color.White) }
    }
}

// ---------------- Files ----------------

/** Square-ish button that sits beside the branch picker. */
@Composable
private fun BarButton(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val p = pal()
    val shape = RoundedCornerShape(9.dp)
    Row(
        Modifier.height(36.dp).widthIn(min = 40.dp).clip(shape).background(p.bgSurface).border(1.dp, p.border, shape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        content = content,
    )
}

/** Marks a file whose latest content isn't in any commit yet. */
@Composable
private fun StateTag(text: String, color: Color) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.clip(shape).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) { Txt(text, 11, FontWeight.SemiBold, color, maxLines = 1) }
}

@Composable
private fun FilesTab(vm: AppViewModel, e: RepoEntry, st: RepoStatus, d: DetailState, onTree: () -> Unit, openSheet: (SheetKind) -> Unit) {
    val p = pal()
    val latest = d.commits.firstOrNull()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // latest commit, one row
        if (latest != null && d.sub.isEmpty()) item {
            Group2 {
                Row(
                    Modifier.fillMaxWidth().clickable { vm.openCommit(latest.sha) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Txt(latest.message.lineSequence().first(), 14, FontWeight.SemiBold, maxLines = 1)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Txt("${latest.author} · ${ago(latest.time)} ·", 12, color = p.muted, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                            Txt(latest.shortSha, 12, color = p.accent, mono = true)
                        }
                    }
                    Icon(Icons.Default.ChevronRight, null, Modifier.size(20.dp), tint = p.muted)
                }
            }
        }
        if (d.sub.isEmpty()) item {
            val parts = listOfNotNull(
                d.meta?.commits?.let { "$it commits" }, d.meta?.branches?.let { "$it branches" },
                d.meta?.tags?.let { "$it tags" }, d.meta?.let { fmtSize(it.sizeBytes) },
            )
            if (parts.isNotEmpty()) Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                parts.forEachIndexed { i, t ->
                    if (i > 0) Box(Modifier.width(1.dp).height(12.dp).background(p.border))
                    Txt(t, 12, FontWeight.Medium, p.muted)
                }
            }
        }
        // path bar
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BarButton(onTree) { Icon(Icons.Default.AccountTree, "File tree", Modifier.size(18.dp), tint = p.text) }
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt("/", 13, color = p.muted, mono = true, modifier = Modifier.clickable { vm.goTo("") })
                    var acc = ""
                    d.sub.split('/').filter { it.isNotEmpty() }.forEach { seg ->
                        acc = if (acc.isEmpty()) seg else "$acc/$seg"
                        val target = acc
                        Txt(" $seg ", 13, mono = true, modifier = Modifier.clickable { vm.goTo(target) })
                        Txt("/", 13, color = p.muted, mono = true)
                    }
                }
                BarButton({ openSheet(SheetKind.Add) }) { Icon(Icons.Default.Add, "Add", Modifier.size(18.dp), tint = p.text) }
            }
        }
        // diverged / behind banner
        if (st.state == RepoState.DIVERGED) item {
            GCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = p.danger)
                    Column(Modifier.weight(1f)) {
                        Txt("Diverged from origin", 13, FontWeight.SemiBold)
                        Txt("${st.ahead} ahead, ${st.behind} behind", 12, color = p.muted)
                    }
                    ActionBtn("Force…", color = p.danger) { openSheet(SheetKind.Force(e.id)) }
                }
            }
        }
        if (st.state == RepoState.AUTH) item {
            GCard(Modifier.fillMaxWidth(), onClick = { openSheet(SheetKind.Settings(e.id)) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Lock, null, Modifier.size(18.dp), tint = p.warn)
                    Txt("Authentication failed", 13, FontWeight.SemiBold)
                }
            }
        }
        // file table: one card, rows separated by dividers
        item {
            GCard(Modifier.fillMaxWidth()) {
                if (d.sub.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().clickable { vm.up() }.heightIn(min = 52.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Folder, null, Modifier.size(20.dp), tint = p.accent)
                        Spacer(Modifier.width(12.dp))
                        Txt("..", 14, mono = true)
                    }
                    HorizontalDivider(color = p.border)
                }
                if (d.files.isEmpty()) Txt("Empty folder", 13, color = p.muted, modifier = Modifier.padding(14.dp))
                d.files.forEachIndexed { fi, f ->
                    if (fi > 0 || d.sub.isNotEmpty()) HorizontalDivider(color = p.border)
                    val path = if (d.sub.isEmpty()) f.name else "${d.sub}/${f.name}"
                    Row(
                        Modifier.fillMaxWidth().clickable { if (f.isDir) vm.navigate(f.name) else vm.openFile(f.name) }
                            .heightIn(min = 52.dp).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when {
                            f.isDir -> Icon(Icons.Default.Folder, null, Modifier.size(20.dp), tint = p.accent)
                            hasThumb(f.name) -> FileThumb(java.io.File(e.path, path), f.name, 44)
                            else -> FileIcon(f.name, 20)
                        }
                        Spacer(Modifier.width(12.dp))
                        Txt(f.name, 14, maxLines = 1, modifier = Modifier.weight(1f))
                        d.fileTimes?.let { times ->
                            val changed = d.changes.any { it.path == path || f.isDir && it.path.startsWith("$path/") }
                            val time = times[f.name]
                            Spacer(Modifier.width(8.dp))
                            when {
                                // folders keep their date unless nothing in them has been committed
                                changed && (!f.isDir || time == null) -> StateTag("Uncommitted", p.warn)
                                time != null -> Txt(ago(time), 13, color = p.muted, maxLines = 1)
                                !f.isDir -> StateTag("Ignored", p.muted)
                                else -> {}
                            }
                        }
                        Spacer(Modifier.width(2.dp))
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                .clickable { openSheet(SheetKind.FileActions(e.id, path, f.isDir)) },
                            Alignment.Center,
                        ) { Icon(Icons.Default.MoreVert, "More", Modifier.size(20.dp), tint = p.muted) }
                    }
                }
            }
        }
        // readme
        d.readme?.let { md ->
            item {
                GCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().background(p.bgRaised).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Description, null, Modifier.size(14.dp), tint = p.muted)
                        Txt("README.md", 12, FontWeight.SemiBold, p.muted)
                    }
                    ReadmeView(md, e.path, d.sub)
                }
            }
        }
    }
}

@Composable
private fun Breadcrumbs(root: String, sub: String, onGo: (String) -> Unit) {
    val p = pal()
    val parts = sub.split('/')
    val scroll = rememberScrollState()
    LaunchedEffect(sub, scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }
    GCard(Modifier.fillMaxWidth()) {
        Row(Modifier.horizontalScroll(scroll).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            (listOf(root) + parts).forEachIndexed { i, label ->
                val last = i == parts.size
                if (i > 0) Txt("/", 13, color = p.muted)
                Box(Modifier.clip(RoundedCornerShape(9.dp)).clickable(enabled = !last) { onGo(parts.take(i).joinToString("/")) }.padding(horizontal = 8.dp, vertical = 10.dp)) {
                    Txt(label, 13, if (last) FontWeight.Bold else FontWeight.Normal, if (last) p.text else p.accent, mono = true, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Stat(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String) {
    val p = pal()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, null, Modifier.size(14.dp), tint = p.muted)
        Txt(value, 13, FontWeight.Bold)
        Txt(label, 12, color = p.muted)
    }
}

// ---------------- Commits ----------------

@Composable
private fun CommitsTab(vm: AppViewModel, d: DetailState) {
    val p = pal()
    val dayFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    var query by remember(d.repoId) { mutableStateOf("") }
    val found by produceState<List<CommitItem>?>(null, query) {
        if (query.isBlank()) value = null else { delay(300); value = vm.searchCommits(query) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "search") { Field(query, { query = it }, "Search commits") }
        if (query.isNotBlank()) {
            if (found == null) item { Txt("Searching…", 13, color = p.muted, modifier = Modifier.padding(8.dp)) }
            else if (found!!.isEmpty()) item { Txt("No matching commits", 13, color = p.muted, modifier = Modifier.padding(8.dp)) }
            else items(found!!, key = { "s_" + it.sha }) { c -> CommitCard(vm, c) }
            return@LazyColumn
        }
        if (d.commits.isEmpty()) item { Txt(if (d.loading) "Loading…" else "No commits yet.", 13, color = p.muted, modifier = Modifier.padding(8.dp)) }
        var group = ""
        d.commits.forEach { c ->
            val g = dayFmt.format(Date(c.time))
            if (g != group) {
                group = g
                item(key = "g_$g") {
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.History, null, Modifier.size(14.dp), tint = p.muted)
                        Txt(g, 12, FontWeight.SemiBold, p.muted)
                    }
                }
            }
            item(key = c.sha) { CommitCard(vm, c) }
        }
        if (d.moreCommits && d.commits.isNotEmpty()) item(key = "more") {
            // reaching the end of the list asks for the next page
            LaunchedEffect(d.commits.size) { vm.loadMoreCommits() }
            Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = p.accent)
            }
        }
    }
}

@Composable
private fun CommitCard(vm: AppViewModel, c: CommitItem) {
    val p = pal()
    GCard(Modifier.fillMaxWidth(), onClick = { vm.openCommit(c.sha) }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(vm, c, 32)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(c.message, 14, FontWeight.SemiBold, maxLines = 2)
                Txt("${c.author} authored ${ago(c.time)}", 12, color = p.muted, maxLines = 1)
            }
            BranchChip(c.shortSha)
        }
    }
}

// ---------------- Commit detail ----------------

@Composable
private fun CommitDetailView(vm: AppViewModel, cd: CommitDetail, onActions: () -> Unit) {
    val p = pal()
    val add = cd.files.sumOf { it.added }
    val del = cd.files.sumOf { it.removed }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (cd.title != null) Txt("Compare ${cd.title}", 16, FontWeight.SemiBold)
                    else {
                        Txt(cd.commit.message, 16, FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Avatar(vm, cd.commit, 24)
                            Txt("${cd.commit.author} authored ${ago(cd.commit.time)}", 12, color = p.muted)
                        }
                        Txt(cd.commit.sha, 11, color = p.muted, mono = true)
                        ActionBtn("Commit actions", Icons.Default.MoreHoriz, modifier = Modifier.fillMaxWidth(), onClick = onActions)
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Description, null, Modifier.size(14.dp), tint = p.muted)
                Txt("${cd.files.size} ${if (cd.files.size == 1) "file" else "files"}", 13, FontWeight.SemiBold)
                Txt("+$add", 13, FontWeight.SemiBold, p.ok)
                Txt("-$del", 13, FontWeight.SemiBold, p.danger)
            }
        }
        itemsIndexed(cd.files, key = { _, f -> f.path }) { i, f ->
            var open by remember(f.path) { mutableStateOf(i == 0) }
            GCard(Modifier.fillMaxWidth().animateContentSize()) {
                Row(
                    Modifier.fillMaxWidth().clickable { open = !open }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FileIcon(f.path, 16)
                    Txt(f.path, 12, mono = true, maxLines = 2, modifier = Modifier.weight(1f))
                    Txt("+${f.added}", 12, FontWeight.SemiBold, p.ok)
                    if (f.removed > 0) Txt("-${f.removed}", 12, FontWeight.SemiBold, p.danger)
                    Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp), tint = p.muted)
                }
                if (open) {
                    HorizontalDivider(color = p.border)
                    if (f.blob != null && hasThumb(f.path)) CommitImage(vm, f.blob, f.deleted) else DiffLines(f.lines, f.path)
                }
            }
        }
    }
}

/** The picture itself for an image that was added, changed or removed in a commit. */
@Composable
private fun CommitImage(vm: AppViewModel, blob: String, deleted: Boolean) {
    val p = pal()
    val loaded by produceState<Pair<Boolean, android.graphics.Bitmap?>>(false to null, blob) { value = true to vm.blobBytes(blob)?.let { decodeImage(it) } }
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (deleted) Txt("Removed in this commit", 12, color = p.muted)
        val b = loaded.second
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgRaised), Alignment.Center) {
            if (b != null) androidx.compose.foundation.Image(
                b.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 480.dp).padding(6.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            ) else Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) {
                if (loaded.first) Txt("Can't preview this image", 13, color = p.muted)
                else CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = p.accent)
            }
        }
    }
}

@Composable
private fun Group2(content: @Composable ColumnScope.() -> Unit) = Group(content)
