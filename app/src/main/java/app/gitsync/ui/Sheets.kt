package app.gitsync.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import app.gitsync.data.RepoStatus
import app.gitsync.git.GitOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface SheetKind {
    data object Clone : SheetKind
    data class Settings(val id: String) : SheetKind
    data class Force(val id: String) : SheetKind
    data class Branch(val id: String) : SheetKind
    data class NewItem(val dir: Boolean) : SheetKind
}

@Composable
fun SheetHost(vm: AppViewModel, ui: UiState, kind: SheetKind?, set: (SheetKind?) -> Unit) {
    val close = { set(null) }
    fun repo(id: String) = ui.repos.firstOrNull { it.id == id }
    AnimatedContent(
        targetState = kind,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) using null },
        label = "sheet",
    ) { k ->
        CompositionLocalProvider(LocalSheetScope provides this) {
            Box(Modifier.fillMaxSize()) {
                when (k) {
                    null -> {}
                    SheetKind.Clone -> AddSheet(vm, close)
                    is SheetKind.Settings -> repo(k.id)?.let { RepoSettingsSheet(vm, it, set) }
                    is SheetKind.Force -> repo(k.id)?.let { ForceSheet(vm, it, ui.statuses[it.id] ?: RepoStatus(), close) }
                    is SheetKind.Branch -> repo(k.id)?.let { BranchSheet(vm, it, close) }
                    is SheetKind.NewItem -> NewItemDialog(k.dir, { vm.createItem(it, k.dir) }, close)
                }
            }
        }
    }
}

// ---------------- Clone / add ----------------

@Composable
fun AddSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val p = pal()
    val ctx = LocalContext.current
    var mode by remember { mutableIntStateOf(0) } // 0 clone, 1 existing folder
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf<String?>(null) }
    var user by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    val pickFolder = rememberFolderPicker { path ->
        if (path != null) folder = path
        else Toast.makeText(ctx, BAD_FOLDER, Toast.LENGTH_LONG).show()
    }

    BottomSheet(onDismiss) {
        Txt("Add project", 20, FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Clone from URL", mode == 0) { mode = 0 }
            Pill("Existing folder", mode == 1) { mode = 1 }
        }
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (mode == 0) {
                Field(url, { url = it }, "Repository URL")
                Field(name, { name = it }, "Name (optional)")
            } else {
                ActionBtn(
                    if (folder == null) "Choose folder" else "Change folder", Icons.Default.FolderOpen,
                    modifier = Modifier.fillMaxWidth(),
                ) { pickFolder() }
                folder?.let { Txt(it, 12, color = p.muted, mono = true) }
            }
        }
        Field(user, { user = it }, "Username")
        Field(token, { token = it }, "Access token", password = true)
        ActionBtn(
            if (mode == 0) "Clone" else "Add", Icons.Default.CloudDownload, filled = true,
            enabled = if (mode == 0) url.isNotBlank() else folder != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (mode == 0) {
                val nm = folderName(name.ifBlank { parseUrl(url).second })
                vm.prepareClone(url, nm, user, token)
            } else vm.addExisting(folder ?: return@ActionBtn, user, token)
            onDismiss()
        }
    }
}

// ---------------- Repo settings ----------------

@Composable
fun RepoSettingsSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    val p = pal()
    var user by remember(e.id) { mutableStateOf(e.username) }
    var token by remember(e.id) { mutableStateOf("") }
    var auto by remember(e.id) { mutableStateOf(e.autoSync) }
    var confirmRemove by remember { mutableStateOf(false) }

    BottomSheet({ set(null) }) {
        Txt("${e.owner.ifBlank { "local" }}/${e.name}", 18, FontWeight.Bold)
        Txt(e.path, 11, color = p.muted, mono = true)
        Field(user, { user = it }, "Username")
        Field(token, { token = it }, "Access token (leave empty to keep)", password = true)
        SwitchRow("Auto sync", auto) { auto = it }
        ActionBtn("Save", Icons.Default.Check, filled = true, modifier = Modifier.fillMaxWidth()) {
            vm.saveRepoSettings(e.id, user.trim(), token.ifBlank { null }, auto)
            set(null)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionBtn("Fetch", Icons.Default.Sync, modifier = Modifier.weight(1f)) { vm.fetch(e.id); set(null) }
            ActionBtn("Force push…", Icons.Default.Warning, color = p.danger, modifier = Modifier.weight(1f)) { set(SheetKind.Force(e.id)) }
        }
        ActionBtn("Remove project", Icons.Default.Delete, color = p.danger, modifier = Modifier.fillMaxWidth()) { confirmRemove = true }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            containerColor = p.bgSurface,
            title = { Text("Remove ${e.name}?") },
            text = { Text("You can keep the files on disk or delete them too.") },
            confirmButton = {
                TextButton({ vm.removeRepo(e.id, true); confirmRemove = false; set(null) }) { Text("Remove & delete files", color = p.danger) }
            },
            dismissButton = {
                TextButton({ vm.removeRepo(e.id, false); confirmRemove = false; set(null) }) { Text("Keep files") }
            },
        )
    }
}

// ---------------- Force push ----------------

@Composable
fun ForceSheet(vm: AppViewModel, e: RepoEntry, st: RepoStatus, onDismiss: () -> Unit) {
    val p = pal()
    BottomSheet(onDismiss) {
        Txt("Force push?", 20, FontWeight.Bold)
        Text(
            buildAnnotatedStringBold(e.branch, st.behind),
            color = p.text,
        )
        HoldButton("Hold to force push") { vm.push(e.id, true); onDismiss() }
        ActionBtn("Cancel", modifier = Modifier.fillMaxWidth(), onClick = onDismiss)
    }
}

private fun buildAnnotatedStringBold(branch: String, behind: Int) =
    androidx.compose.ui.text.buildAnnotatedString {
        append("This overwrites ")
        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)); append(branch); pop()
        append(" on the remote")
        if (behind > 0) append(" and discards the $behind commit${if (behind == 1) "" else "s"} you don't have")
        append(". Those commits may be unrecoverable.")
    }

// ---------------- Branches ----------------

@Composable
fun BranchSheet(vm: AppViewModel, e: RepoEntry, onDismiss: () -> Unit) {
    val p = pal()
    val list by produceState<List<Pair<String, Boolean>>?>(null, e.id) {
        value = withContext(Dispatchers.IO) { runCatching { GitOps.branches(e) }.getOrDefault(emptyList()) }
    }
    BottomSheet(onDismiss) {
        Txt("Switch branch", 20, FontWeight.Bold)
        val l = list
        if (l == null) Txt("Loading…", 13, color = p.muted)
        else if (l.isEmpty()) Txt("No branches found.", 13, color = p.muted)
        else l.forEach { (name, local) ->
            Row(
                Modifier.fillMaxWidth().clickable { if (name != e.branch) vm.checkout(e.id, name); onDismiss() }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.CallSplit, null, Modifier.size(16.dp), tint = p.muted)
                Txt(name, 14, mono = true, modifier = Modifier.weight(1f))
                if (!local) Txt("remote", 11, color = p.muted)
                if (name == e.branch) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = p.accent)
            }
        }
    }
}

// ---------------- New file / dir ----------------

@Composable
fun NewItemDialog(dir: Boolean, onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    val p = pal()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bgSurface,
        title = { Text(if (dir) "New directory" else "New file") },
        text = { Field(name, { name = it }, "Name", mono = true) },
        confirmButton = { TextButton({ onCreate(name); onDismiss() }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
