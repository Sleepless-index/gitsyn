package app.gitsync.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import app.gitsync.data.RepoEntry
import app.gitsync.git.GitActions
import app.gitsync.git.GitOps
import app.gitsync.git.StashItem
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
    var name by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val list = loaded(e.id) { GitOps.branches(e) }

    BottomSheet(onDismiss) {
        Txt("Branches", 20, FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(name, { name = it }, "New branch", Modifier.weight(1f), mono = true)
            ActionBtn("Create", filled = true, enabled = name.isNotBlank()) {
                val n = name.trim()
                vm.op(e.id, "Branch") { r, _, _ -> GitActions.createBranch(r, n) }
                onDismiss()
            }
        }
        if (list == null) Txt("Loading…", 13, color = p.muted)
        else list.forEach { (branch, local) ->
            val current = branch == e.branch
            var menu by remember(branch) { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().clickable { if (!current) vm.checkout(e.id, branch); onDismiss() },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.CallSplit, null, Modifier.size(16.dp), tint = p.muted)
                Txt(branch, 14, mono = true, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                if (!local) Txt("remote", 11, color = p.muted)
                if (current) Icon(Icons.Default.Check, null, Modifier.padding(end = 14.dp).size(16.dp), tint = p.accent)
                else Box {
                    IconBtn(Icons.Default.MoreVert) { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        val rev = if (local) branch else "origin/$branch"
                        DropdownMenuItem(text = { Text("Merge into ${e.branch}") }, onClick = {
                            menu = false; vm.op(e.id, "Merge") { r, _, who -> GitActions.merge(r, rev, who) }; onDismiss()
                        })
                        DropdownMenuItem(text = { Text("Rebase ${e.branch} onto this") }, onClick = {
                            menu = false; vm.op(e.id, "Rebase") { r, _, who -> GitActions.rebase(r, rev, who) }; onDismiss()
                        })
                        DropdownMenuItem(text = { Text(if (local) "Delete" else "Delete on remote", color = p.danger) }, onClick = {
                            menu = false
                            ask = if (local) Ask("Delete $branch?", "Commits only on this branch are lost.", "Delete") {
                                vm.op(e.id, "Branch") { r, _, _ -> GitActions.deleteBranch(r, branch, true) }; onDismiss()
                            } else Ask("Delete origin/$branch?", "This removes it for everyone.", "Delete") {
                                vm.op(e.id, "Branch") { r, t, _ -> GitActions.deleteRemoteBranch(r, t, branch) }; onDismiss()
                            }
                        })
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
