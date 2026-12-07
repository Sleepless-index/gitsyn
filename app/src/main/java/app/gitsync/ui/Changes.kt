package app.gitsync.ui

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.ChangeItem
import app.gitsync.data.Hunk
import app.gitsync.data.RepoEntry
import app.gitsync.git.GitActions

@Composable
fun ChangesTab(vm: AppViewModel, e: RepoEntry, d: DetailState, busy: Boolean, openSheet: (SheetKind) -> Unit) {
    val p = pal()
    var msg by remember(e.id) { mutableStateOf("") }
    var amend by remember(e.id) { mutableStateOf(false) }
    // files are included unless unticked, so new changes are picked up automatically
    var skipped by remember(e.id) { mutableStateOf(emptySet<String>()) }
    var discarding by remember { mutableStateOf<List<String>?>(null) }
    val op = d.opState
    val conflicts = d.changes.count { it.kind == "conflict" }
    // files committed in part: the numbers of the changes chosen inside them
    var parts by remember(e.id) { mutableStateOf(emptyMap<String, Set<Int>>()) }
    val selected = d.changes.map { it.path }.filter { op.active || (it !in skipped && parts[it]?.isEmpty() != true) }

    fun commit(push: Boolean) {
        vm.commitFiles(e.id, selected, msg.trim(), amend, push, parts.filterKeys { it in selected })
        msg = ""; amend = false; skipped = emptySet(); parts = emptyMap()
    }

    Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(
                    if (d.changes.isEmpty()) "Working tree clean" else "${selected.size} of ${d.changes.size} selected",
                    13, FontWeight.SemiBold, p.muted, modifier = Modifier.weight(1f),
                )
                IconBtn(Icons.Default.MoreVert) {
                    openSheet(SheetKind.Changes(e.id, msg.trim(), d.changes.map { it.path }, d.changes.filter { it.kind == "untracked" }.map { it.path }, op.active) { msg = "" })
                }
            }
        }
        items(d.changes, key = { it.path }) { c ->
            ChangeRow(
                vm, e, c, busy,
                checked = c.path in selected,
                selectable = !op.active,
                onCheck = { on ->
                    skipped = if (on) skipped - c.path else skipped + c.path
                    if (on && parts[c.path]?.isEmpty() == true) parts = parts - c.path
                },
                parts = parts[c.path],
                onParts = { s -> parts = if (s == null) parts - c.path else parts + (c.path to s) },
                onDiscard = { discarding = listOf(c.path) },
            )
        }
    }

    if (!op.rebasing) {
        val ready = !busy && conflicts == 0 &&
            (if (amend) true else if (op.active) true else selected.isNotEmpty() && msg.isNotBlank())
        Column(Modifier.fillMaxWidth().background(p.bgSurface).imePadding()) {
            HorizontalDivider(color = p.border)
            Column(Modifier.navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(msg, { msg = it }, "Commit message")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!op.active) Row(
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { amend = !amend }.padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(amend, { amend = it }, colors = CheckboxDefaults.colors(checkedColor = p.accent))
                        Txt("Amend", 13)
                    }
                    Spacer(Modifier.weight(1f))
                    ActionBtn("Commit", Icons.Default.Check, enabled = ready) { commit(false) }
                    if (!amend) ActionBtn("Commit & push", Icons.Default.CloudUpload, filled = true, enabled = ready) { commit(true) }
                }
            }
        }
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
    parts: Set<Int>?, onParts: (Set<Int>?) -> Unit,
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
            FileIcon(c.path, 16)
            Spacer(Modifier.width(8.dp))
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
                    if (c.kind == "untracked") ActionBtn("Ignore") { vm.ignore(c.path) }
                    ActionBtn("Discard", color = p.danger, enabled = !busy && selectable) { onDiscard() }
                }
            }
            val lines by produceState<List<String>?>(null, c.path, c.kind) { value = vm.diffFor(c.path) }
            val hunks by produceState(emptyList<Hunk>(), c.path, c.kind) { value = if (c.kind == "modified") vm.hunks(c.path) else emptyList() }
            HorizontalDivider(color = p.border)
            if (hunks.size > 1 && selectable) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    if (parts == null) ActionBtn("Choose parts", Icons.Default.Checklist) { onParts(hunks.map { it.index }.toSet()) }
                    else ActionBtn("Whole file", Icons.Default.InsertDriveFile) { onParts(null) }
                }
            }
            if (parts != null && hunks.isNotEmpty()) {
                hunks.forEach { h ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            h.index in parts, { on -> onParts(if (on) parts + h.index else parts - h.index) },
                            colors = CheckboxDefaults.colors(checkedColor = p.accent),
                        )
                        Txt(h.header, 11, color = p.accent, mono = true)
                    }
                    DiffLines(h.lines, c.path)
                }
            } else if (lines == null) Txt("Loading…", 12, color = p.muted, modifier = Modifier.padding(12.dp))
            else DiffLines(lines!!, c.path)
        }
    }
}
