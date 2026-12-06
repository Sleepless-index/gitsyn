package app.gitsync.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.BlameLine
import app.gitsync.data.RepoEntry
import app.gitsync.git.GitActions
import app.gitsync.git.GitOps
import app.gitsync.git.More
import app.gitsync.git.Parts
import app.gitsync.git.StashItem
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A pending destructive action waiting for confirmation. */
private class Ask(val title: String, val text: String, val button: String, val run: () -> Unit)

@Composable
private fun AskDialog(ask: Ask?, clear: () -> Unit) {
    if (ask != null) ConfirmDialog(ask.title, ask.text, ask.button, ask.run, clear)
}

@Composable
private fun <T> loaded(key: Any, block: () -> List<T>): List<T>? {
    val list by produceState<List<T>?>(null, key) { value = withContext(Dispatchers.IO) { runCatching(block).getOrDefault(emptyList()) } }
    return list
}

@Composable
fun BranchSheet(vm: AppViewModel, e: RepoEntry, onDismiss: () -> Unit) {
    val p = pal()
    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val list = loaded(e.id) { GitOps.branches(e) }
    val found = list.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }

    BottomSheet(
        onDismiss,
        // a fixed height keeps the search field still while results change
        tall = (list?.size ?: 0) > 6,
        header = {
            Txt("Branches", 20, FontWeight.Bold)
            Field(query, { query = it }, "Search branches")
        },
        footer = {
            if (creating) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(name, { name = it }, "Branch name", Modifier.weight(1f), mono = true)
                val from = renaming
                ActionBtn(if (from != null) "Rename" else "Create", filled = true, enabled = name.isNotBlank()) {
                    val n = name.trim()
                    if (from != null) vm.op(e.id, "Rename branch") { r, _, _ -> More.renameBranch(r, from, n) }
                    else vm.op(e.id, "Branch") { r, _, _ -> GitActions.createBranch(r, n) }
                    onDismiss()
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionBtn("New branch", Icons.Default.Add, filled = true, modifier = Modifier.weight(1f)) {
                    name = query.trim(); creating = true
                }
                ActionBtn("Rename ${e.branch}", Icons.Default.Edit, modifier = Modifier.weight(1f)) {
                    name = e.branch; renaming = e.branch; creating = true
                }
            }
        },
    ) {
        if (list == null) Txt("Loading…", 13, color = p.muted)
        else if (found.isEmpty()) Txt("No matching branches", 13, color = p.muted)
        listOf(true to "LOCAL", false to "REMOTE").forEach { (local, label) ->
            val group = found.filter { it.local == local }
            if (group.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Txt(label, 11, FontWeight.SemiBold, p.muted, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                group.forEach { b ->
                    val current = local && b.name == e.branch
                    val open = expanded == b.name
                    val rev = if (local) b.name else "origin/${b.name}"
                    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SheetRow(
                            Icons.Default.CallSplit, b.name,
                            sub = if (current) "Current · ${ago(b.time)}" else ago(b.time),
                            selected = current, mono = true,
                            trailing = {
                                if (current) Icon(Icons.Default.Check, null, Modifier.padding(horizontal = 13.dp).size(18.dp), tint = p.accent)
                                else IconBtn(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.MoreVert) {
                                    expanded = if (open) null else b.name
                                }
                            },
                        ) { if (!current) vm.checkout(e.id, b.name); onDismiss() }
                        if (open && !current) Column(
                            Modifier.padding(start = 56.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ActionBtn("Merge into ${e.branch}", Icons.Default.CallMerge, modifier = Modifier.fillMaxWidth()) {
                                vm.op(e.id, "Merge") { r, _, who -> GitActions.merge(r, rev, who) }; onDismiss()
                            }
                            ActionBtn("Rebase ${e.branch} onto this", Icons.Default.LowPriority, modifier = Modifier.fillMaxWidth()) {
                                vm.op(e.id, "Rebase") { r, _, who -> GitActions.rebase(r, rev, who) }; onDismiss()
                            }
                            ActionBtn("Compare with ${e.branch}", Icons.Default.CompareArrows, modifier = Modifier.fillMaxWidth()) {
                                vm.openCommit(e.branch, rev, "${b.name} to ${e.branch}"); onDismiss()
                            }
                            if (local) ActionBtn("Rename", Icons.Default.Edit, modifier = Modifier.fillMaxWidth()) {
                                name = b.name; renaming = b.name; creating = true
                            }
                            ActionBtn(if (local) "Delete" else "Delete on remote", Icons.Default.Delete, color = p.danger, modifier = Modifier.fillMaxWidth()) {
                                ask = if (local) Ask("Delete ${b.name}?", "Commits only on this branch are lost.", "Delete") {
                                    vm.op(e.id, "Branch") { r, _, _ -> GitActions.deleteBranch(r, b.name, true) }; onDismiss()
                                } else Ask("Delete origin/${b.name}?", "This removes it for everyone.", "Delete") {
                                    vm.op(e.id, "Branch") { r, t, _ -> GitActions.deleteRemoteBranch(r, t, b.name) }; onDismiss()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    AskDialog(ask) { ask = null }
}

@Composable
fun StashSheet(vm: AppViewModel, e: RepoEntry, onDismiss: () -> Unit) {
    val p = pal()
    var ask by remember { mutableStateOf<Ask?>(null) }
    val list: List<StashItem>? = loaded(e.id) { GitActions.stashes(e) }
    BottomSheet(onDismiss) {
        Txt("Stashes", 20, FontWeight.Bold)
        if (list != null && list.isEmpty()) Txt("No stashes", 13, color = p.muted)
        list?.forEach { s ->
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(s.message, 13, mono = true, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionBtn("Pop", filled = true) { vm.op(e.id, "Stash") { r, _, _ -> GitActions.stashApply(r, s.index, true) }; onDismiss() }
                        ActionBtn("Apply") { vm.op(e.id, "Stash") { r, _, _ -> GitActions.stashApply(r, s.index, false) }; onDismiss() }
                        ActionBtn("Drop", color = p.danger) {
                            ask = Ask("Drop stash?", s.message, "Drop") { vm.op(e.id, "Stash") { r, _, _ -> GitActions.stashDrop(r, s.index) }; onDismiss() }
                        }
                    }
                }
            }
        }
    }
    AskDialog(ask) { ask = null }
}

@Composable
fun TagsSheet(vm: AppViewModel, e: RepoEntry, onDismiss: () -> Unit) {
    val p = pal()
    var name by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val list: List<String>? = loaded(e.id) { GitActions.tags(e) }
    BottomSheet(onDismiss) {
        Txt("Tags", 20, FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(name, { name = it }, "New tag on HEAD", Modifier.weight(1f), mono = true)
            ActionBtn("Create", filled = true, enabled = name.isNotBlank()) {
                val n = name.trim()
                vm.op(e.id, "Tag") { r, _, _ -> GitActions.createTag(r, n) }; onDismiss()
            }
        }
        if (list != null && list.isEmpty()) Txt("No tags", 13, color = p.muted)
        list?.forEach { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(t, 14, mono = true, modifier = Modifier.weight(1f))
                IconBtn(Icons.Default.Delete) {
                    ask = Ask("Delete tag $t?", "Only the local tag is removed.", "Delete") { vm.op(e.id, "Tag") { r, _, _ -> GitActions.deleteTag(r, t) }; onDismiss() }
                }
            }
        }
        if (!list.isNullOrEmpty()) ActionBtn("Push tags", Icons.Default.CloudUpload, modifier = Modifier.fillMaxWidth()) {
            vm.op(e.id, "Push tags") { r, t, _ -> GitActions.pushTags(r, t) }; onDismiss()
        }
    }
    AskDialog(ask) { ask = null }
}

@Composable
fun CommitSheet(vm: AppViewModel, e: RepoEntry, sha: String, onDismiss: () -> Unit) {
    val p = pal()
    val ctx = LocalContext.current
    val short = sha.take(8)
    var name by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            vm.op(e.id, "Export patch") { r, _, _ ->
                val bytes = GitActions.formatPatch(r, sha)
                ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("Can't write there")
                "Patch saved"
            }
            onDismiss()
        }
    }
    fun run(action: String, block: (RepoEntry) -> String) {
        vm.op(e.id, action) { r, _, _ -> block(r) }; vm.closeCommit(); onDismiss()
    }

    BottomSheet(onDismiss) {
        Txt("Commit $short", 20, FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionBtn("Cherry-pick", modifier = Modifier.weight(1f)) {
                vm.op(e.id, "Cherry-pick") { r, _, who -> GitActions.cherryPick(r, sha, who) }; vm.closeCommit(); onDismiss()
            }
            ActionBtn("Revert", modifier = Modifier.weight(1f)) {
                vm.op(e.id, "Revert") { r, _, who -> GitActions.revert(r, sha, who) }; vm.closeCommit(); onDismiss()
            }
        }
        ActionBtn("Compare with ${e.branch}", Icons.Default.CompareArrows, modifier = Modifier.fillMaxWidth()) {
            vm.openCommit(e.branch, sha, "$short to ${e.branch}"); onDismiss()
        }
        ActionBtn("Export as .patch", Icons.Default.Download, modifier = Modifier.fillMaxWidth()) { export.launch("$short.patch") }
        Field(name, { name = it }, "Name for a new branch or tag", mono = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionBtn("Branch here", enabled = name.isNotBlank(), modifier = Modifier.weight(1f)) {
                val n = name.trim(); run("Branch") { GitActions.createBranch(it, n, sha) }
            }
            ActionBtn("Tag here", enabled = name.isNotBlank(), modifier = Modifier.weight(1f)) {
                val n = name.trim(); run("Tag") { GitActions.createTag(it, n, sha) }
            }
        }
        Txt("Reset ${e.branch} to this commit", 14, FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionBtn("Soft", modifier = Modifier.weight(1f)) { run("Reset") { GitActions.reset(it, sha, "soft") } }
            ActionBtn("Mixed", modifier = Modifier.weight(1f)) { run("Reset") { GitActions.reset(it, sha, "mixed") } }
            ActionBtn("Hard", color = p.danger, modifier = Modifier.weight(1f)) {
                ask = Ask("Hard reset to $short?", "Uncommitted changes are lost.", "Reset") { run("Reset") { GitActions.reset(it, sha, "hard") } }
            }
        }
        Txt("Soft and mixed keep your files. Hard overwrites them.", 11, color = p.muted)
    }
    AskDialog(ask) { ask = null }
}

@Composable
fun HistorySheet(vm: AppViewModel, e: RepoEntry, path: String, set: (SheetKind?) -> Unit) {
    val p = pal()
    val list = loaded(path) { GitOps.fileLog(e, path) }
    BottomSheet({ set(null) }, tall = (list?.size ?: 0) > 5) {
        Txt(path.substringAfterLast('/'), 20, FontWeight.Bold, mono = true, maxLines = 1)
        if (list == null) Txt("Loading…", 13, color = p.muted)
        else if (list.isEmpty()) Txt("No commits touched this file", 13, color = p.muted)
        list?.forEach { c ->
            SheetRow(Icons.Default.History, c.message, sub = "${c.author} · ${ago(c.time)} · ${c.shortSha}") {
                vm.openCommit(c.sha); set(null)
            }
        }
    }
}

@Composable
fun BlameSheet(vm: AppViewModel, e: RepoEntry, path: String, set: (SheetKind?) -> Unit) {
    val p = pal()
    val result by produceState<Result<List<BlameLine>>?>(null, path) {
        value = withContext(Dispatchers.IO) { runCatching { Parts.blame(e, path) } }
    }
    val list = result?.getOrNull()
    // each block of lines from one commit gets the same tint, neighbours alternate
    val shades = remember(list) {
        var on = false
        list.orEmpty().mapIndexed { i, l -> if (i > 0 && list!![i - 1].sha != l.sha) on = !on; on }
    }
    BottomSheet(
        { set(null) }, tall = true, scroll = false,
        header = { Txt(path.substringAfterLast('/'), 20, FontWeight.Bold, mono = true, maxLines = 1) },
    ) {
        if (result == null) Txt("Loading…", 13, color = p.muted)
        else if (list == null) Txt(result!!.exceptionOrNull()?.message ?: "Blame failed", 13, color = p.muted)
        else LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(list) { i, l ->
                val first = i == 0 || list[i - 1].sha != l.sha
                Row(
                    Modifier.fillMaxWidth().background(if (shades[i]) p.accent.copy(alpha = 0.07f) else Color.Transparent)
                        .clickable(enabled = l.sha.isNotEmpty()) { vm.openCommit(l.sha); set(null) }.padding(vertical = 1.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.width(92.dp).padding(horizontal = 6.dp)) {
                        if (first) {
                            Txt(l.sha.take(7).ifEmpty { "-------" }, 10, color = p.accent, mono = true, maxLines = 1)
                            Txt(l.author, 10, color = p.muted, maxLines = 1)
                        }
                    }
                    Txt("${l.number}", 10, color = p.muted, mono = true, modifier = Modifier.width(32.dp))
                    Txt(l.text, 11, mono = true, softWrap = false, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
