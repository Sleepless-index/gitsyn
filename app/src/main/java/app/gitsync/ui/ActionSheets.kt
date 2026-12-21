package app.gitsync.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import app.gitsync.data.RepoEntry
import app.gitsync.git.GitActions
import app.gitsync.git.More

/** "+" on the Files tab. */
@Composable
fun AddFileSheet(vm: AppViewModel, set: (SheetKind?) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        vm.copyIn(uris)
        set(null)
    }
    BottomSheet({ set(null) }) {
        Txt("Add", 20, FontWeight.Bold)
        SheetRow(Icons.Default.NoteAdd, "New file") { set(SheetKind.NewItem(false)) }
        SheetRow(Icons.Default.FileUpload, "Upload files") { picker.launch("*/*") }
        SheetRow(Icons.Default.CreateNewFolder, "New directory") { set(SheetKind.NewItem(true)) }
    }
}

/** Long-press on Pull. */
@Composable
fun PullSheet(vm: AppViewModel, e: RepoEntry, onDismiss: () -> Unit) {
    BottomSheet(onDismiss) {
        Txt("Pull", 20, FontWeight.Bold)
        SheetRow(Icons.Default.CloudDownload, "Pull", sub = "Merges remote commits") { vm.pull(e.id); onDismiss() }
        SheetRow(Icons.Default.LowPriority, "Pull with rebase", sub = "Replays your commits on top") {
            vm.op(e.id, "Pull") { r, t, who -> GitActions.pullRebase(r, t, who) }; onDismiss()
        }
        SheetRow(Icons.Default.Sync, "Fetch only") { vm.fetch(e.id); onDismiss() }
    }
}

/** Long-press on Push. */
@Composable
fun PushSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    BottomSheet({ set(null) }) {
        Txt("Push", 20, FontWeight.Bold)
        SheetRow(Icons.Default.CloudUpload, "Push") { vm.push(e.id, false); set(null) }
        SheetRow(Icons.Default.Sell, "Push tags") {
            vm.op(e.id, "Tag") { r, t, _ -> GitActions.pushTags(r, t) }; set(null)
        }
        SheetRow(Icons.Default.Warning, "Force push…", sub = "Overwrites the remote branch", danger = true) { set(SheetKind.Force(e.id)) }
    }
}

/** Overflow menu on the Changes tab. */
@Composable
fun ChangesSheet(vm: AppViewModel, e: RepoEntry, k: SheetKind.Changes, busy: Boolean, set: (SheetKind?) -> Unit) {
    val ctx = LocalContext.current
    var discarding by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    val dirty = k.paths.isNotEmpty() && !k.inOperation
    val patchPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) vm.op(e.id, "Apply patch") { r, _, who ->
                val n = GitActions.apply(r, bytes).size
                if (n == 0) "Patch changed nothing" else "Applied to $n ${if (n == 1) "file" else "files"}"
            }
        }
        set(null)
    }
    BottomSheet({ set(null) }) {
        Txt("Changes", 20, FontWeight.Bold)
        SheetGrid(listOf(
            { m -> SheetRow(Icons.Default.Inventory2, "Stash changes", enabled = dirty && !busy, modifier = m, tile = true) {
                val msg = k.message
                vm.op(e.id, "Stash") { r, _, who -> GitActions.stash(r, msg, who) }
                k.onStashed(); set(null)
            } },
            { m -> SheetRow(Icons.Default.Layers, "Stashes", enabled = !busy, modifier = m, tile = true) { set(SheetKind.Stash(e.id)) } },
            { m -> SheetRow(Icons.Default.Edit, "Rewrite recent commits", enabled = !k.inOperation && !busy, modifier = m, tile = true) { set(SheetKind.Rewrite(e.id)) } },
            { m -> SheetRow(Icons.Default.Description, "Apply patch file", enabled = !busy, modifier = m, tile = true) { patchPicker.launch(arrayOf("*/*")) } },
            { m -> SheetRow(Icons.Default.Delete, "Discard all changes", danger = true, enabled = dirty && !busy, modifier = m, tile = true) { discarding = true } },
            { m -> SheetRow(Icons.Default.CleaningServices, "Remove untracked files", danger = true, enabled = !k.inOperation && !busy, modifier = m, tile = true) { cleaning = true } },
        ))
    }
    if (cleaning) {
        val untracked = k.untracked
        ConfirmDialog(
            "Remove untracked files?",
            if (untracked.isEmpty()) "Nothing to remove." else "${untracked.size} new ${if (untracked.size == 1) "file is" else "files are"} deleted. Ignored files stay.",
            "Remove",
            { vm.op(e.id, "Clean") { r, _, _ -> More.clean(r) }; set(null) },
            { cleaning = false },
        )
    }
    if (discarding) ConfirmDialog(
        "Discard all changes?", "Uncommitted work in ${k.paths.size} ${if (k.paths.size == 1) "file" else "files"} is lost.", "Discard",
        { vm.op(e.id, "Discard") { r, _, _ -> GitActions.discard(r, k.paths) }; set(null) },
        { discarding = false },
    )
}

/** The ⋮ on a file or folder in the Files tab. */
@Composable
fun FileActionsSheet(vm: AppViewModel, e: RepoEntry, k: SheetKind.FileActions, set: (SheetKind?) -> Unit) {
    val ctx = LocalContext.current
    val name = k.path.substringAfterLast('/')
    var mode by remember { mutableStateOf("") } // "", rename, move
    var text by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    BottomSheet({ set(null) }) {
        Txt(name, 20, FontWeight.Bold, mono = true, maxLines = 1)
        when (mode) {
            "rename" -> {
                Field(text, { text = it }, "New name", mono = true)
                ActionBtn("Rename", Icons.Default.Check, filled = true, enabled = text.isNotBlank() && text != name, modifier = Modifier.fillMaxWidth()) {
                    vm.renameItem(k.path, text); set(null)
                }
            }
            "move" -> {
                Field(text, { text = it }, "Folder inside the project (empty for the top)", mono = true)
                ActionBtn("Move here", Icons.Default.Check, filled = true, modifier = Modifier.fillMaxWidth()) {
                    vm.moveItem(k.path, text); set(null)
                }
            }
            else -> {
                val items = buildList<@Composable (Modifier) -> Unit> {
                    if (!k.isDir) {
                        add { m -> SheetRow(Icons.Default.Visibility, "Open", modifier = m, tile = true) { vm.openPath(k.path); set(null) } }
                        add { m -> SheetRow(Icons.Default.Edit, "Edit", modifier = m, tile = true) { vm.openPath(k.path, edit = true); set(null) } }
                        add { m -> SheetRow(Icons.Default.OpenInNew, "Open with", modifier = m, tile = true) { sendFile(ctx, java.io.File(e.path, k.path), false); set(null) } }
                        add { m -> SheetRow(Icons.Default.Share, "Share", modifier = m, tile = true) { sendFile(ctx, java.io.File(e.path, k.path), true); set(null) } }
                        add { m -> SheetRow(Icons.Default.History, "History", modifier = m, tile = true) { set(SheetKind.History(e.id, k.path)) } }
                        add { m -> SheetRow(Icons.Default.Person, "Blame", modifier = m, tile = true) { set(SheetKind.Blame(e.id, k.path)) } }
                    }
                    add { m -> SheetRow(Icons.Default.DriveFileRenameOutline, "Rename", modifier = m, tile = true) { text = name; mode = "rename" } }
                    add { m -> SheetRow(Icons.Default.DriveFileMove, "Move", modifier = m, tile = true) { text = k.path.substringBeforeLast('/', ""); mode = "move" } }
                }
                SheetGrid(items)
                SheetRow(Icons.Default.Delete, "Delete", sub = if (k.isDir) "Removes the folder and everything in it" else null, danger = true, tile = true) { deleting = true }
            }
        }
    }
    if (deleting) ConfirmDialog(
        "Delete $name?", if (k.isDir) "The folder and all its files are removed." else "The file is removed from the project folder.", "Delete",
        { vm.deleteItem(k.path); set(null) }, { deleting = false },
    )
}

/** Hands a file to another app, either to view it or to share it. */
private fun sendFile(ctx: android.content.Context, f: java.io.File, share: Boolean) {
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val ext = f.extension.lowercase()
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        val intent = if (share) android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType(mime).putExtra(android.content.Intent.EXTRA_STREAM, uri)
        else android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, mime)
        intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(android.content.Intent.createChooser(intent, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { android.widget.Toast.makeText(ctx, "No app can open this file", android.widget.Toast.LENGTH_SHORT).show() }
}
