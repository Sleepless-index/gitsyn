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
        ActionGrid(
            listOf(
                Act(Icons.Default.NoteAdd, "New file") { set(SheetKind.NewItem(false)) },
                Act(Icons.Default.CreateNewFolder, "New folder") { set(SheetKind.NewItem(true)) },
                Act(Icons.Default.FileUpload, "Upload") { picker.launch("*/*") },
            ),
        )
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
                // format-patch output carries commits, plain diffs only touch the working tree
                if (String(bytes, 0, minOf(bytes.size, 200)).startsWith("From ")) GitActions.am(r, bytes, who)
                else "Applied to ${GitActions.apply(r, bytes).size} files"
            }
        }
        set(null)
    }
    BottomSheet({ set(null) }) {
        Txt("Changes", 20, FontWeight.Bold)
        ActionGrid(
            listOf(
                Act(Icons.Default.Inventory2, "Stash changes", enabled = dirty && !busy) {
                    val m = k.message
                    vm.op(e.id, "Stash") { r, _, who -> GitActions.stash(r, m, who) }
                    k.onStashed(); set(null)
                },
                Act(Icons.Default.Layers, "Stashes", enabled = !busy) { set(SheetKind.Stash(e.id)) },
                Act(Icons.Default.Description, "Apply patch", enabled = !busy) { patchPicker.launch(arrayOf("*/*")) },
                Act(Icons.Default.Edit, "Rewrite commits", enabled = !k.inOperation && !busy) { set(SheetKind.Rewrite(e.id)) },
                Act(Icons.Default.CleaningServices, "Remove untracked", danger = true, enabled = !k.inOperation && !busy) { cleaning = true },
                Act(Icons.Default.Delete, "Discard all", danger = true, enabled = dirty && !busy) { discarding = true },
            ),
        )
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
                val file = java.io.File(e.path, k.path)
                ActionGrid(
                    buildList {
                        if (!k.isDir) {
                            add(Act(Icons.Default.Visibility, "Open") { vm.openPath(k.path); set(null) })
                            add(Act(Icons.Default.Edit, "Edit") { vm.openPath(k.path, edit = true); set(null) })
                            add(Act(Icons.Default.OpenInNew, "Open with") { sendFile(ctx, file, false); set(null) })
                            add(Act(Icons.Default.Share, "Share") { sendFile(ctx, file, true); set(null) })
                            add(Act(Icons.Default.History, "History") { set(SheetKind.History(e.id, k.path)) })
                            add(Act(Icons.Default.Person, "Blame") { set(SheetKind.Blame(e.id, k.path)) })
                        }
                        add(Act(Icons.Default.DriveFileRenameOutline, "Rename") { text = name; mode = "rename" })
                        add(Act(Icons.Default.DriveFileMove, "Move") { text = k.path.substringBeforeLast('/', ""); mode = "move" })
                        add(Act(Icons.Default.Delete, "Delete", danger = true) { deleting = true })
                    },
                )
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
