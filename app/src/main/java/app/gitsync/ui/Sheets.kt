package app.gitsync.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import app.gitsync.git.Ssh

sealed interface SheetKind {
    data object Clone : SheetKind
    data class Settings(val id: String) : SheetKind
    data class Force(val id: String) : SheetKind
    data class Branch(val id: String) : SheetKind
    data class NewItem(val dir: Boolean) : SheetKind
    data class Stash(val id: String) : SheetKind
    data class Tags(val id: String) : SheetKind
    data class Commit(val id: String, val sha: String) : SheetKind
    data object Add : SheetKind
    data class FileActions(val id: String, val path: String, val isDir: Boolean) : SheetKind
    data object Browse : SheetKind
    data class Issues(val id: String) : SheetKind
    data class Remotes(val id: String) : SheetKind
    data class Reflog(val id: String) : SheetKind
    data class Rewrite(val id: String) : SheetKind
    data class History(val id: String, val path: String) : SheetKind
    data class Blame(val id: String, val path: String) : SheetKind
    data class Pull(val id: String) : SheetKind
    data class Push(val id: String) : SheetKind
    data class Changes(val id: String, val message: String, val paths: List<String>, val untracked: List<String>, val inOperation: Boolean, val onStashed: () -> Unit) : SheetKind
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
                    SheetKind.Clone -> AddSheet(vm, ui, close) { set(SheetKind.Browse) }
                    is SheetKind.Settings -> repo(k.id)?.let { RepoSettingsSheet(vm, it, set) }
                    is SheetKind.Force -> repo(k.id)?.let { ForceSheet(vm, it, ui.statuses[it.id] ?: RepoStatus(), close) }
                    is SheetKind.Branch -> repo(k.id)?.let { BranchSheet(vm, it, close) }
                    is SheetKind.Stash -> repo(k.id)?.let { StashSheet(vm, it, close) }
                    is SheetKind.Tags -> repo(k.id)?.let { TagsSheet(vm, it, close) }
                    is SheetKind.Commit -> repo(k.id)?.let { CommitSheet(vm, it, k.sha, close) }
                    SheetKind.Add -> AddFileSheet(vm, set)
                    is SheetKind.FileActions -> repo(k.id)?.let { FileActionsSheet(vm, it, k, set) }
                    SheetKind.Browse -> BrowseSheet(vm, ui, set)
                    is SheetKind.Issues -> repo(k.id)?.let { IssuesSheet(vm, it, set) }
                    is SheetKind.Remotes -> repo(k.id)?.let { RemotesSheet(vm, it, set) }
                    is SheetKind.Reflog -> repo(k.id)?.let { ReflogSheet(vm, it, set) }
                    is SheetKind.Rewrite -> repo(k.id)?.let { RewriteSheet(vm, it, set) }
                    is SheetKind.History -> repo(k.id)?.let { HistorySheet(vm, it, k.path, set) }
                    is SheetKind.Blame -> repo(k.id)?.let { BlameSheet(vm, it, k.path, set) }
                    is SheetKind.Pull -> repo(k.id)?.let { PullSheet(vm, it, close) }
                    is SheetKind.Push -> repo(k.id)?.let { PushSheet(vm, it, set) }
                    is SheetKind.Changes -> repo(k.id)?.let { ChangesSheet(vm, it, k, k.id in ui.busy, set) }
                    is SheetKind.NewItem -> NewItemDialog(k.dir, { vm.createItem(it, k.dir) }, close)
                }
            }
        }
    }
}

// ---------------- Clone / add ----------------

@Composable
fun AddSheet(vm: AppViewModel, ui: UiState, onDismiss: () -> Unit, browse: () -> Unit = {}) {
    val p = pal()
    val ctx = LocalContext.current
    var mode by remember { mutableIntStateOf(0) } // 0 clone, 1 existing folder, 2 new repository
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf<String?>(null) }
    var user by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    val pickFolder = rememberFolderPicker { path ->
        if (path != null) folder = path
        else Toast.makeText(ctx, BAD_FOLDER, Toast.LENGTH_LONG).show()
    }
    val ssh = Ssh.isSshUrl(url)

    var nested by remember { mutableStateOf(true) }
    var base by remember { mutableStateOf(ui.prefs.repoBase) }
    var creds by remember { mutableStateOf(false) }
    val pickBase = rememberFolderPicker { path ->
        if (path != null) base = path else Toast.makeText(ctx, BAD_FOLDER, Toast.LENGTH_LONG).show()
    }
    val repoName = folderName(parseUrl(url).second)
    val target = if (nested) java.io.File(base, repoName).path else base
    val taken = mode == 0 && url.isNotBlank() && java.io.File(target).let { it.isFile || !it.list().isNullOrEmpty() }
    val account = ui.accounts.firstOrNull { it.host == app.gitsync.git.Hosts.split(url)?.first }

    BottomSheet(
        onDismiss,
        header = { Txt("Add project", 20, FontWeight.Bold) },
        footer = {
            Segmented(listOf("Clone", "Existing folder", "New repo"), mode) { mode = it }
            ActionBtn(
                if (mode == 0) "Clone" else if (mode == 1) "Add" else "Create", Icons.Default.CloudDownload, filled = true,
                enabled = (if (mode == 0) url.isNotBlank() && !taken && base.isNotBlank() else folder != null) &&
                    !(ssh && mode == 0 && ui.sshPublicKey.isBlank()),
                modifier = Modifier.fillMaxWidth(),
            ) {
                when (mode) {
                    0 -> vm.prepareClone(
                        url, repoName, user.ifBlank { account?.user.orEmpty() }, token.ifBlank { account?.token.orEmpty() },
                        target,
                    )
                    1 -> vm.addExisting(folder ?: return@ActionBtn, user, token)
                    else -> vm.addNew(folder ?: return@ActionBtn, url, user, token)
                }
                onDismiss()
            }
        },
    ) {
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (mode == 0 && ui.accounts.isNotEmpty()) {
                ActionBtn("Browse your repositories", Icons.Default.Search, modifier = Modifier.fillMaxWidth(), onClick = browse)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(Modifier.weight(1f), color = p.border)
                    Txt("or", 12, color = p.muted)
                    HorizontalDivider(Modifier.weight(1f), color = p.border)
                }
            }
            if (mode != 1) Field(url, { url = it }, if (mode == 0) "Repository URL (HTTPS or SSH)" else "Remote URL (optional)", mono = true)
            if (mode == 0) {
                GCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth().clickable { pickBase() }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Txt("Save in", 14, FontWeight.SemiBold)
                                Txt(base.ifBlank { "Choose a folder" }, 12, color = p.muted, mono = true, maxLines = 1)
                            }
                            Txt("Change", 14, FontWeight.SemiBold, p.accent)
                        }
                        HorizontalDivider(color = p.border)
                        SwitchRow("Folder named after the repo", nested) { nested = it }
                        if (taken) Txt("That folder already has files", 12, color = p.warn, modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
            } else {
                if (mode == 1 || mode == 2) ActionBtn(
                    if (folder == null) "Choose folder" else "Change folder", Icons.Default.FolderOpen,
                    modifier = Modifier.fillMaxWidth(),
                ) { pickFolder() }
                folder?.let { Txt(it, 12, color = p.muted, mono = true) }
            }
            if (ssh) {
                if (ui.sshPublicKey.isBlank()) Txt("Add an SSH key in Settings first", 12, color = p.warn)
            } else if (account == null) {
                Row(
                    Modifier.fillMaxWidth().clickable { creds = !creds }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt("Private repo", 14, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(if (creds) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp), tint = p.muted)
                }
                if (creds) {
                    Field(user, { user = it }, "Username")
                    Field(token, { token = it }, "Access token", password = true)
                }
            }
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
    var remote by remember(e.id) { mutableStateOf(e.remoteUrl) }
    var aName by remember(e.id) { mutableStateOf(e.authorName) }
    var aEmail by remember(e.id) { mutableStateOf(e.authorEmail) }

    val chevron: @Composable () -> Unit = { Icon(Icons.Default.ChevronRight, null, Modifier.padding(end = 8.dp).size(20.dp), tint = p.muted) }
    BottomSheet(
        { set(null) },
        header = {
            Txt("${e.owner.ifBlank { "local" }}/${e.name}", 20, FontWeight.Bold, maxLines = 1)
            Txt(e.path, 11, color = p.muted, mono = true, maxLines = 1)
        },
        footer = {
            ActionBtn("Save", Icons.Default.Check, filled = true, modifier = Modifier.fillMaxWidth()) {
                vm.saveRepoSettings(e.id, user.trim(), token.ifBlank { null }, auto, remote, aName, aEmail)
                set(null)
            }
        },
    ) {
        SectionLabel("Remote")
        Field(remote, { remote = it }, "URL", mono = true)
        if (!Ssh.isSshUrl(remote)) {
            Field(user, { user = it }, "Username")
            Field(token, { token = it }, "Access token, empty keeps the current one", password = true)
        }
        SectionLabel("Commit author, empty uses Settings")
        Field(aName, { aName = it }, "Name")
        Field(aEmail, { aEmail = it }, "Email")
        SectionLabel("Sync")
        GCard(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { SwitchRow("Auto sync", auto) { auto = it } }
        }
        SectionLabel("More")
        SheetRow(Icons.Default.Sell, "Tags", trailing = chevron) { set(SheetKind.Tags(e.id)) }
        SheetRow(Icons.Default.Cloud, "Remotes", trailing = chevron) { set(SheetKind.Remotes(e.id)) }
        SheetRow(Icons.Default.BugReport, "Issues and pull requests", trailing = chevron) { set(SheetKind.Issues(e.id)) }
        SheetRow(Icons.Default.RestorePage, "Reflog", trailing = chevron) { set(SheetKind.Reflog(e.id)) }
        SheetRow(Icons.Default.Delete, "Remove project", danger = true) { confirmRemove = true }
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
