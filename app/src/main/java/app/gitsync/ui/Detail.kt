package app.gitsync.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    Column(Modifier.fillMaxSize().background(p.bgApp).statusBarsPadding()) {
        // header
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.AutoMirrored.Filled.ArrowBack, p.accent) { vm.back() }
            Column(Modifier.weight(1f)) {
                Txt(
                    if (commit != null) "Commit ${commit.commit.shortSha}" else "${e.owner.ifBlank { "local" }}/${e.name}",
                    16, FontWeight.Bold, maxLines = 1,
                )
                Txt(
                    if (commit != null) "authored by ${commit.commit.author}" else e.branch,
                    12, color = p.muted, mono = commit == null, maxLines = 1,
                )
            }
            if (busy) {
                Box(Modifier.size(44.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent) }
            } else IconBtn(Icons.Default.Sync) { vm.sync(e.id) }
            IconBtn(Icons.Default.Settings) { openSheet(SheetKind.Settings(e.id)) }
        }
        HorizontalDivider(color = p.border)

        if (commit == null) {
            Row(Modifier.fillMaxWidth().background(p.bgSurface)) {
                listOf("Files", "Commits", if (d.changes.isNotEmpty()) "Changes ${d.changes.size}" else "Changes").forEachIndexed { i, label ->
                    val sel = d.tab == i
                    Column(
                        Modifier.weight(1f).height(44.dp).clickable { vm.setTab(i) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Spacer(Modifier.weight(1f))
                        Txt(label, 13, FontWeight.SemiBold, if (sel) p.text else p.muted)
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (sel) p.accent else Color.Transparent))
                    }
                }
            }
            HorizontalDivider(color = p.border)
        } else {
            Txt(
                "${e.name} / Commits / ${commit.commit.shortSha}", 12, color = p.muted, mono = true, maxLines = 1,
                modifier = Modifier.fillMaxWidth().background(p.bgSurface).padding(horizontal = 14.dp, vertical = 10.dp),
            )
            HorizontalDivider(color = p.border)
        }

        Box(Modifier.weight(1f)) {
            when {
                commit != null -> CommitDetailView(commit)
                d.tab == 0 -> FilesTab(vm, e, st, d, busy, openSheet)
                d.tab == 1 -> CommitsTab(vm, d)
                else -> ChangesTab(vm, e, d, busy)
            }
        }
    }
}

// ---------------- Files ----------------

@Composable
private fun FilesTab(vm: AppViewModel, e: RepoEntry, st: RepoStatus, d: DetailState, busy: Boolean, openSheet: (SheetKind) -> Unit) {
    val p = pal()
    var pushOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? -> if (uri != null) vm.copyIn(uri) }
    val latest = d.commits.firstOrNull()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // project header
        item {
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(p.bgRaised), Alignment.Center) {
                            Txt(e.name.take(1).uppercase(), 18, FontWeight.Bold)
                        }
                        Txt(e.name, 18, FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.Language, null, Modifier.size(16.dp), tint = p.muted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Stat(Icons.Default.History, d.meta?.commits?.toString() ?: "–", "Commits")
                        Stat(Icons.Default.CallSplit, d.meta?.branches?.toString() ?: "–", "Branches")
                        Stat(Icons.Default.Info, d.meta?.tags?.toString() ?: "–", "Tags")
                    }
                    Stat(Icons.Default.Storage, d.meta?.let { fmtSize(it.sizeBytes) } ?: "–", "Project storage")
                    if (e.remoteUrl.isNotBlank()) Txt(e.remoteUrl, 11, color = p.muted, mono = true, maxLines = 1)
                    Txt(e.path, 11, color = p.muted, mono = true, maxLines = 1)
                }
            }
        }
        // latest commit
        if (latest != null) item {
            GCard(Modifier.fillMaxWidth(), onClick = { pushOpen = !pushOpen }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(p.accent), Alignment.Center) {
                            Txt(latest.author.take(1).uppercase(), 11, FontWeight.Bold, Color.White)
                        }
                        Txt(latest.shortSha, 12, FontWeight.SemiBold, p.accent, mono = true)
                        Txt(ago(latest.time), 12, color = p.muted, modifier = Modifier.weight(1f))
                        Icon(if (pushOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp), tint = p.muted)
                    }
                    if (pushOpen) {
                        Txt(latest.message, 14, FontWeight.SemiBold)
                        Txt("${latest.author} authored ${ago(latest.time)}", 12, color = p.muted)
                    }
                }
            }
        }
        // action bar
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(6.dp)).background(p.bgSurface)
                        .border(1.dp, p.border, RoundedCornerShape(6.dp))
                        .clickable { openSheet(SheetKind.Branch(e.id)) }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.CallSplit, null, Modifier.size(14.dp), tint = p.muted)
                    Txt(e.branch, 13, mono = true, maxLines = 1, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp), tint = p.muted)
                }
                Box {
                    ActionBtn("", Icons.Default.Add) { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("New file") }, leadingIcon = { Icon(Icons.Default.NoteAdd, null) },
                            onClick = { menu = false; openSheet(SheetKind.NewItem(false)) })
                        DropdownMenuItem(text = { Text("Upload file") }, leadingIcon = { Icon(Icons.Default.FileUpload, null) },
                            onClick = { menu = false; picker.launch("*/*") })
                        DropdownMenuItem(text = { Text("New directory") }, leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) },
                            onClick = { menu = false; openSheet(SheetKind.NewItem(true)) })
                    }
                }
                ActionBtn(if (st.behind > 0) "Pull ${st.behind}" else "Pull", Icons.Default.CloudDownload, filled = true, enabled = !busy) { vm.pull(e.id) }
                ActionBtn(if (st.ahead > 0) "Push ${st.ahead}" else "Push", Icons.Default.CloudUpload, enabled = !busy) { vm.push(e.id, false) }
            }
        }
        // diverged / behind banner
        if (st.state == RepoState.DIVERGED) item {
            GCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = p.danger)
                    Column(Modifier.weight(1f)) {
                        Txt("Diverged from origin", 13, FontWeight.SemiBold)
                        Txt("${st.ahead} ahead, ${st.behind} behind. Pull to merge, or force push to overwrite the remote.", 12, color = p.muted)
                    }
                    ActionBtn("Force…", color = p.danger) { openSheet(SheetKind.Force(e.id)) }
                }
            }
        }
        if (st.state == RepoState.AUTH) item {
            GCard(Modifier.fillMaxWidth(), onClick = { openSheet(SheetKind.Settings(e.id)) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Lock, null, Modifier.size(18.dp), tint = p.warn)
                    Column(Modifier.weight(1f)) {
                        Txt("Authentication failed", 13, FontWeight.SemiBold)
                        Txt("Tap to update your username or access token.", 12, color = p.muted)
                    }
                }
            }
        }
        // file table
        item {
            GCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().background(p.bgRaised).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Txt("Name", 12, FontWeight.SemiBold, p.muted, modifier = Modifier.weight(1f))
                    Txt("Last update", 12, FontWeight.SemiBold, p.muted)
                }
                if (d.sub.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().clickable { vm.up() }.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Folder, null, Modifier.size(18.dp), tint = p.accent)
                        Spacer(Modifier.width(10.dp))
                        Txt("..", 14, mono = true)
                        Spacer(Modifier.weight(1f))
                        Txt(d.sub, 11, color = p.muted, mono = true, maxLines = 1)
                    }
                    HorizontalDivider(color = p.border)
                }
                if (d.files.isEmpty()) Txt("Empty folder", 13, color = p.muted, modifier = Modifier.padding(14.dp))
                d.files.forEach { f ->
                    HorizontalDivider(color = p.border)
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = f.isDir) { vm.navigate(f.name) }.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (f.isDir) Icons.Default.Folder else Icons.Default.Description, null, Modifier.size(18.dp), tint = if (f.isDir) p.accent else p.muted)
                        Spacer(Modifier.width(10.dp))
                        Txt(f.name, 14, maxLines = 1, modifier = Modifier.weight(1f))
                        Txt(ago(f.modified), 11, color = p.muted)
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
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        md.lines().filter { it.isNotBlank() && !it.trim().startsWith("```") }.take(14).forEach { line ->
                            if (line.startsWith("#")) Txt(line.trimStart('#').trim(), 16, FontWeight.Bold)
                            else Txt(line.trim(), 13, color = p.muted)
                        }
                    }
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            item(key = c.sha) {
                GCard(Modifier.fillMaxWidth(), onClick = { vm.openCommit(c.sha) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Txt(c.message, 14, FontWeight.SemiBold, maxLines = 2)
                            Txt("${c.author} authored ${ago(c.time)}", 12, color = p.muted, maxLines = 1)
                        }
                        BranchChip(c.shortSha)
                    }
                }
            }
        }
    }
}

// ---------------- Changes ----------------

@Composable
private fun ChangesTab(vm: AppViewModel, e: RepoEntry, d: DetailState, busy: Boolean) {
    val p = pal()
    var msg by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (d.changes.isEmpty()) {
                        Txt("Working tree clean", 14, FontWeight.SemiBold)
                        Txt("Edit files in this folder, or add some from the Files tab, and they'll show up here.", 12, color = p.muted)
                    } else {
                        Txt("${d.changes.size} changed ${if (d.changes.size == 1) "file" else "files"}", 14, FontWeight.SemiBold)
                        Field(msg, { msg = it }, "Commit message")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ActionBtn("Commit all", Icons.Default.Check, enabled = msg.isNotBlank() && !busy) { vm.commit(e.id, msg.trim(), false); msg = "" }
                            ActionBtn("Commit & push", Icons.Default.CloudUpload, filled = true, enabled = msg.isNotBlank() && !busy) { vm.commit(e.id, msg.trim(), true); msg = "" }
                        }
                    }
                }
            }
        }
        items(d.changes, key = { it.path }) { c ->
            var open by remember(c.path) { mutableStateOf(false) }
            val color = when (c.kind) {
                "conflict" -> p.danger
                "deleted" -> p.danger
                "added", "untracked" -> p.ok
                else -> p.warn
            }
            GCard(Modifier.fillMaxWidth(), onClick = { open = !open }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(c.path, 12, mono = true, maxLines = 2, modifier = Modifier.weight(1f))
                    Txt(c.kind.uppercase(), 10, FontWeight.Bold, color)
                }
                if (open) {
                    val lines by produceState<List<String>?>(null, c.path) { value = vm.diffFor(c.path) }
                    HorizontalDivider(color = p.border)
                    if (lines == null) Txt("Loading…", 12, color = p.muted, modifier = Modifier.padding(12.dp))
                    else DiffLines(lines!!)
                }
            }
        }
    }
}

// ---------------- Commit detail ----------------

@Composable
private fun CommitDetailView(cd: CommitDetail) {
    val p = pal()
    val add = cd.files.sumOf { it.added }
    val del = cd.files.sumOf { it.removed }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt(cd.commit.message, 16, FontWeight.SemiBold)
                    Txt("${cd.commit.author} authored ${ago(cd.commit.time)}", 12, color = p.muted)
                    Txt(cd.commit.sha, 11, color = p.muted, mono = true)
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
            GCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().clickable { open = !open }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Txt(f.path, 12, mono = true, maxLines = 2, modifier = Modifier.weight(1f))
                    Txt("+${f.added}", 12, FontWeight.SemiBold, p.ok)
                    if (f.removed > 0) Txt("-${f.removed}", 12, FontWeight.SemiBold, p.danger)
                    Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp), tint = p.muted)
                }
                if (open) {
                    HorizontalDivider(color = p.border)
                    DiffLines(f.lines)
                }
            }
        }
    }
}

@Composable
fun DiffLines(lines: List<String>) {
    val p = pal()
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(IntrinsicSize.Max)) {
            lines.forEach { l ->
                val bg = when {
                    l.startsWith("+") -> p.ok.copy(alpha = 0.22f)
                    l.startsWith("-") -> p.danger.copy(alpha = 0.22f)
                    l.startsWith("@@") -> p.accent.copy(alpha = 0.15f)
                    else -> Color.Transparent
                }
                Txt(
                    l.ifEmpty { " " }, 11, mono = true, softWrap = false,
                    modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 8.dp, vertical = 1.dp),
                )
            }
        }
    }
}
