package app.gitsync.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.CommitItem
import app.gitsync.data.RepoEntry
import app.gitsync.git.GitOps
import app.gitsync.git.More
import app.gitsync.git.RewriteStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun RemotesSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    val p = pal()
    var version by remember { mutableIntStateOf(0) }
    val list by produceState<List<app.gitsync.data.RemoteItem>?>(null, e.id, version) {
        value = withContext(Dispatchers.IO) { runCatching { More.remotes(e) }.getOrDefault(emptyList()) }
    }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    BottomSheet({ set(null) }) {
        Txt("Remotes", 20, FontWeight.Bold)
        if (list == null) Txt("Loading…", 13, color = p.muted)
        list?.forEach { r ->
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(r.name, 14, FontWeight.SemiBold)
                    Txt(r.url, 11, color = p.muted, mono = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionBtn("Fetch") { vm.op(e.id, "Fetch") { x, t, _ -> GitOps.fetch(x, t, r.name); "Fetched ${r.name}" }; set(null) }
                        ActionBtn("Push ${e.branch}") { vm.op(e.id, "Push") { x, t, _ -> GitOps.push(x, t, false, r.name); "Pushed to ${r.name}" }; set(null) }
                        if (r.name != "origin") ActionBtn("Remove", color = p.danger) {
                            vm.op(e.id, "Remote") { x, _, _ -> More.removeRemote(x, r.name) }; version++
                        }
                    }
                }
            }
        }
        Txt("Add a remote", 14, FontWeight.SemiBold)
        Field(name, { name = it }, "Name", mono = true)
        Field(url, { url = it }, "URL", mono = true)
        ActionBtn("Add", Icons.Default.Add, filled = true, enabled = name.isNotBlank() && url.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            vm.op(e.id, "Remote") { x, _, _ -> More.addRemote(x, name.trim(), url.trim()) }
            name = ""; url = ""; version++
        }
    }
}

@Composable
fun ReflogSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    val p = pal()
    val list by produceState<List<app.gitsync.data.ReflogItem>?>(null, e.id) {
        value = withContext(Dispatchers.IO) { runCatching { More.reflog(e) }.getOrDefault(emptyList()) }
    }
    BottomSheet({ set(null) }, tall = (list?.size ?: 0) > 5) {
        Txt("Reflog", 20, FontWeight.Bold)
        if (list == null) Txt("Loading…", 13, color = p.muted)
        else if (list!!.isEmpty()) Txt("Nothing recorded yet", 13, color = p.muted)
        list?.forEach { r ->
            SheetRow(Icons.Default.History, r.message.ifBlank { "Update" }, sub = "${r.sha.take(8)} · ${ago(r.time)}") {
                set(SheetKind.Commit(e.id, r.sha))
            }
        }
    }
}

private class Row2(val c: CommitItem, var action: String = "pick", var message: String = "")

private val ACTIONS = listOf("pick", "reword", "squash", "fixup", "drop")

@Composable
fun RewriteSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    val p = pal()
    var count by remember { mutableIntStateOf(5) }
    val rows = remember { mutableStateListOf<Row2>() }
    val all by produceState<List<CommitItem>?>(null, e.id) {
        value = withContext(Dispatchers.IO) { runCatching { GitOps.log(e, 10) }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(all, count) {
        rows.clear()
        all?.take(count)?.forEach { rows += Row2(it) }
    }
    // rows are shown newest first, git wants oldest first
    val kept = rows.filter { it.action != "drop" }.reversed()
    val bad = kept.firstOrNull()?.action.let { it == "squash" || it == "fixup" }
    val untouched = rows.all { it.action == "pick" } && rows.map { it.c.sha } == all?.take(count)?.map { it.sha }
    BottomSheet(
        { set(null) }, tall = true,
        header = {
            Txt("Rewrite recent commits", 20, FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 5, 10).forEach { n -> Pill("Last $n", count == n) { count = n } }
            }
        },
        footer = {
            if (bad) Txt("The oldest commit can't be squashed", 12, color = p.warn)
            ActionBtn(
                "Apply", Icons.Default.Check, filled = true, enabled = !bad && !untouched && rows.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val window = rows.map { it.c.sha }
                val steps = kept.map { RewriteStep(it.c.sha, it.action, it.message.trim()) }
                vm.op(e.id, "Rewrite") { r, _, who -> More.rewrite(r, window, steps, who) }
                set(null)
            }
        },
    ) {
        if (all == null) Txt("Loading…", 13, color = p.muted)
        rows.forEachIndexed { i, r ->
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(
                            r.c.message, 13, FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f),
                            color = if (r.action == "drop") p.muted else p.text,
                        )
                        IconBtn(Icons.Default.KeyboardArrowUp) { if (i > 0) { val x = rows[i]; rows[i] = rows[i - 1]; rows[i - 1] = x } }
                        IconBtn(Icons.Default.KeyboardArrowDown) { if (i < rows.lastIndex) { val x = rows[i]; rows[i] = rows[i + 1]; rows[i + 1] = x } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ACTIONS.forEach { a ->
                            Pill(a, r.action == a) {
                                val at = rows.indexOf(r)
                                rows[at] = Row2(r.c, a, r.message)
                            }
                        }
                    }
                    if (r.action == "reword") Field(
                        r.message, { m -> val at = rows.indexOf(r); rows[at] = Row2(r.c, "reword", m) }, "New message",
                    )
                }
            }
        }
        Txt("Newest first. Squash and fixup merge into the commit below.", 11, color = p.muted)
    }
}

@Composable
fun BrowseSheet(vm: AppViewModel, ui: UiState, set: (SheetKind?) -> Unit) {
    val p = pal()
    var acc by remember { mutableStateOf(ui.accounts.firstOrNull()) }
    var query by remember { mutableStateOf("") }
    val result by produceState<Result<List<app.gitsync.git.HostRepo>>?>(null, acc) {
        value = null
        value = acc?.let { vm.hostRepos(it) }
    }
    val shown = result?.getOrNull().orEmpty().filter { it.fullName.contains(query.trim(), ignoreCase = true) }
    BottomSheet(
        { set(SheetKind.Clone) }, tall = true,
        header = {
            Txt("Your repositories", 20, FontWeight.Bold)
            Field(query, { query = it }, "Search")
        },
        footer = {
            if (ui.accounts.size > 1) Segmented(ui.accounts.map { it.host }, ui.accounts.indexOf(acc).coerceAtLeast(0)) { acc = ui.accounts[it] }
        },
    ) {
        if (result == null) Txt("Loading…", 13, color = p.muted)
        else if (result!!.isFailure) Txt(result!!.exceptionOrNull()?.message ?: "Couldn't load", 13, color = p.warn)
        else if (shown.isEmpty()) Txt("No repositories found", 13, color = p.muted)
        shown.forEach { r ->
            SheetRow(
                if (r.private) Icons.Default.Lock else Icons.Default.Folder, r.fullName,
                sub = r.description.ifBlank { null },
            ) {
                val a = acc ?: return@SheetRow
                val n = folderName(r.fullName.substringAfterLast('/'))
                val dest = java.io.File(ui.prefs.repoBase, n)
                // straight into the repository folder when it is free, otherwise ask where
                vm.prepareClone(
                    r.url, n, a.user, a.token,
                    if (ui.prefs.repoBase.isNotBlank() && !dest.isFile && dest.list().isNullOrEmpty()) dest.path else null,
                )
                set(null)
            }
        }
    }
}

@Composable
fun IssuesSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    val p = pal()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pulls by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    val result by produceState<Result<List<app.gitsync.git.Issue>>?>(null, pulls, open, version) {
        value = null
        value = vm.hostIssues(e, pulls, open)
    }
    BottomSheet(
        { set(null) }, tall = true,
        header = {
            Txt("Issues and pull requests", 20, FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Issues", !pulls) { pulls = false }
                Pill("Pull requests", pulls) { pulls = true }
                Pill("Open", open) { open = true }
                Pill("Closed", !open) { open = false }
            }
        },
        footer = {
            if (creating) {
                Field(title, { title = it }, "Title")
                Field(text, { text = it }, "Description")
                ActionBtn("Create issue", Icons.Default.Check, filled = true, enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    vm.createIssue(e, title.trim(), text.trim()); title = ""; text = ""; creating = false; pulls = false; version++
                }
            } else if (!pulls) ActionBtn("New issue", Icons.Default.Add, filled = true, modifier = Modifier.fillMaxWidth()) { creating = true }
        },
    ) {
        if (result == null) Txt("Loading…", 13, color = p.muted)
        else if (result!!.isFailure) Txt(result!!.exceptionOrNull()?.message ?: "Couldn't load", 13, color = p.warn)
        else if (result!!.getOrNull().orEmpty().isEmpty()) Txt("Nothing here", 13, color = p.muted)
        result?.getOrNull()?.forEach { i ->
            SheetRow(
                if (pulls) Icons.Default.CallMerge else Icons.Default.BugReport, i.title,
                sub = "#${i.number} · ${i.author} · ${ago(i.time)}",
            ) {
                runCatching {
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(i.url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }
}
