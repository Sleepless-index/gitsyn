package app.gitsync.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.ChangeItem
import app.gitsync.data.RepoEntry
import app.gitsync.git.GitActions

@Composable
fun ChangesTab(vm: AppViewModel, e: RepoEntry, d: DetailState, busy: Boolean, openSheet: (SheetKind) -> Unit) {
    val p = pal()
    val ctx = LocalContext.current
    var msg by remember(e.id) { mutableStateOf("") }
    var amend by remember(e.id) { mutableStateOf(false) }
    // files are included unless unticked, so new changes are picked up automatically
    var skipped by remember(e.id) { mutableStateOf(emptySet<String>()) }
    var menu by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf<List<String>?>(null) }
    val op = d.opState
    val conflicts = d.changes.count { it.kind == "conflict" }
    val selected = d.changes.map { it.path }.filter { op.active || it !in skipped }

    val patchPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) vm.op(e.id, "Apply patch") { r, _, who ->
                // format-patch output carries commits, plain diffs only touch the working tree
                if (String(bytes, 0, minOf(bytes.size, 200)).startsWith("From ")) GitActions.am(r, bytes, who)
                else "Applied to ${GitActions.apply(r, bytes).size} files"
            }
        }
    }

    fun commit(push: Boolean) {
        vm.commitFiles(e.id, selected, msg.trim(), amend, push)
        msg = ""; amend = false; skipped = emptySet()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (op.active) item {
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(if (op.rebasing) "Rebase in progress" else if (op.merging) "Merge in progress" else "Cherry-pick or revert in progress", 14, FontWeight.SemiBold)
                    Txt(if (conflicts > 0) "$conflicts conflicts to resolve" else "Ready to finish", 12, color = if (conflicts > 0) p.warn else p.ok)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionBtn("Abort", color = p.danger, enabled = !busy) { vm.op(e.id, "Abort") { r, _, _ -> GitActions.abort(r) } }
                        if (op.rebasing) ActionBtn("Continue", filled = true, enabled = !busy && conflicts == 0) {
                            vm.op(e.id, "Rebase") { r, _, _ -> GitActions.continueRebase(r) }
                        }
                    }
                }
            }
        }
        item {
            GCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(
                            if (d.changes.isEmpty()) "Working tree clean" else "${selected.size} of ${d.changes.size} selected",
                            14, FontWeight.SemiBold, modifier = Modifier.weight(1f),
                        )
                        Box {
                            IconBtn(Icons.Default.MoreVert) { menu = true }
                            DropdownMenu(menu, { menu = false }) {
                                @Composable
                                fun entry(label: String, enabled: Boolean = true, run: () -> Unit) =
                                    DropdownMenuItem(text = { Text(label) }, enabled = enabled && !busy, onClick = { menu = false; run() })
                                entry("Stash changes", d.changes.isNotEmpty() && !op.active) {
                                    val m = msg.trim()
                                    vm.op(e.id, "Stash") { r, _, who -> GitActions.stash(r, m, who) }
                                    msg = ""
                                }
                                entry("Stashes") { openSheet(SheetKind.Stash(e.id)) }
                                entry("Apply patch file") { patchPicker.launch(arrayOf("*/*")) }
                                entry("Discard all changes", d.changes.isNotEmpty() && !op.active) { discarding = d.changes.map { it.path } }
                            }
                        }
                    }
                    if (!op.rebasing) {
                        Field(msg, { msg = it }, "Commit message")
                        if (!op.active) SwitchRow("Amend last commit", amend) { amend = it }
                        val ready = !busy && conflicts == 0 &&
                            (if (amend) true else if (op.active) true else selected.isNotEmpty() && msg.isNotBlank())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ActionBtn("Commit", Icons.Default.Check, enabled = ready) { commit(false) }
                            if (!amend) ActionBtn("Commit & push", Icons.Default.CloudUpload, filled = true, enabled = ready) { commit(true) }
                        }
                    }
                }
            }
        }
        items(d.changes, key = { it.path }) { c ->
            ChangeRow(
                vm, e, c, busy,
                checked = c.path in selected,
                selectable = !op.active,
                onCheck = { on -> skipped = if (on) skipped - c.path else skipped + c.path },
                onDiscard = { discarding = listOf(c.path) },
            )
        }
    }

    discarding?.let { paths ->
        ConfirmDialog(
            "Discard changes?",
            if (paths.size == 1) "${paths[0]} goes back to the last commit." else "${paths.size} files go back to the last commit. New files are deleted.",
            "Discard",
            { vm.op(e.id, "Discard") { r, _, _ -> GitActions.discard(r, paths) } },
        ) { discarding = null }
    }
}

@Composable
private fun ChangeRow(
    vm: AppViewModel, e: RepoEntry, c: ChangeItem, busy: Boolean,
    checked: Boolean, selectable: Boolean, onCheck: (Boolean) -> Unit, onDiscard: () -> Unit,
) {
    val p = pal()
    var open by remember(c.path) { mutableStateOf(false) }
    val conflict = c.kind == "conflict"
    val color = when (c.kind) {
        "conflict", "deleted" -> p.danger
        "added", "untracked" -> p.ok
        else -> p.warn
    }
    GCard(Modifier.fillMaxWidth().animateContentSize()) {
        Row(Modifier.clickable { open = !open }.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, onCheck, enabled = selectable, colors = CheckboxDefaults.colors(checkedColor = p.accent))
            Txt(c.path, 12, mono = true, maxLines = 2, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            Spacer(Modifier.width(8.dp))
            Txt(c.kind.uppercase(), 10, FontWeight.Bold, color)
        }
        if (open) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (conflict) {
                    ActionBtn("Ours", enabled = !busy) { vm.op(e.id, "Resolve") { r, _, _ -> GitActions.takeSide(r, c.path, true) } }
                    ActionBtn("Theirs", enabled = !busy) { vm.op(e.id, "Resolve") { r, _, _ -> GitActions.takeSide(r, c.path, false) } }
                    ActionBtn("Edit") { vm.openPath(c.path) }
                    ActionBtn("Resolved", filled = true, enabled = !busy) { vm.op(e.id, "Resolve") { r, _, _ -> GitActions.markResolved(r, c.path) } }
                } else {
                    if (c.kind != "deleted") ActionBtn("Open") { vm.openPath(c.path) }
                    ActionBtn("Discard", color = p.danger, enabled = !busy && selectable) { onDiscard() }
                }
            }
            val lines by produceState<List<String>?>(null, c.path, c.kind) { value = vm.diffFor(c.path) }
            HorizontalDivider(color = p.border)
            if (lines == null) Txt("Loading…", 12, color = p.muted, modifier = Modifier.padding(12.dp))
            else DiffLines(lines!!)
        }
    }
}
