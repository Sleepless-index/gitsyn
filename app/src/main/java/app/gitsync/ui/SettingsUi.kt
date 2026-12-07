package app.gitsync.ui

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.RepoEntry
import app.gitsync.git.Ssh
import app.gitsync.git.Hosts
import app.gitsync.git.More
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------- building blocks ----------------

/** A group of rows in one rounded block. */
@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) {
    GCard(Modifier.fillMaxWidth()) { Column(content = content) }
}

/** Flat icon, title, current value and a chevron. */
@Composable
fun NavRow(
    icon: ImageVector, title: String, value: String? = null, last: Boolean = false,
    danger: Boolean = false, chevron: Boolean = true, mono: Boolean = false, onClick: () -> Unit,
) {
    val p = pal()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (danger) p.danger else p.muted)
        Txt(title, 15, FontWeight.SemiBold, if (danger) p.danger else p.text, maxLines = 1, modifier = Modifier.weight(1f))
        if (value != null) Txt(value, 13, color = p.muted, mono = mono, maxLines = 1, modifier = Modifier.widthIn(max = 170.dp))
        if (chevron) Icon(Icons.Default.ChevronRight, null, Modifier.size(20.dp), tint = p.muted)
    }
    if (!last) HorizontalDivider(Modifier.padding(start = 50.dp), color = p.border)
}

/** A row with a switch, laid out like [NavRow]. */
@Composable
fun SwitchNavRow(icon: ImageVector, title: String, checked: Boolean, last: Boolean = false, onChange: (Boolean) -> Unit) {
    val p = pal()
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.heightIn(min = 56.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = p.muted)
        Txt(title, 15, FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.White),
        )
    }
    if (!last) HorizontalDivider(Modifier.padding(start = 50.dp), color = p.border)
}

// ---------------- Settings screen ----------------

@Composable
fun SettingsScreen(vm: AppViewModel, ui: UiState, openSheet: (SheetKind) -> Unit) {
    val p = pal()
    val pr = ui.prefs
    val ctx = LocalContext.current
    val pickBase = rememberFolderPicker { path ->
        if (path != null) vm.setPrefs(pr.copy(repoBase = path))
        else Toast.makeText(ctx, BAD_FOLDER, Toast.LENGTH_LONG).show()
    }
    val name = pr.authorName.ifBlank { "GitSYN" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenHeader("Settings")

        Group {
            Row(
                Modifier.fillMaxWidth().clickable { openSheet(SheetKind.Author) }.heightIn(min = 76.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(p.accent), Alignment.Center) {
                    Txt(name.first().uppercase(), 20, FontWeight.Bold, Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Txt(name, 16, FontWeight.Bold, maxLines = 1)
                    Txt(pr.authorEmail.ifBlank { "No email set" }, 13, color = p.muted, maxLines = 1)
                }
                Txt("Edit", 13, FontWeight.SemiBold, p.accent)
            }
        }
        Txt("Signs your commits", 12, color = p.muted, modifier = Modifier.padding(start = 4.dp, top = 8.dp))

        SectionLabel("Sync")
        Group {
            NavRow(Icons.Default.Sync, "Auto sync", if (pr.autoSync) "Every ${interval(pr.intervalMin)}" else "Off") { openSheet(SheetKind.SyncPrefs) }
            NavRow(Icons.Default.Folder, "Repository folder", "/" + pr.repoBase.trimEnd('/').substringAfterLast('/'), last = true) { pickBase() }
        }

        SectionLabel("Sign in")
        Group {
            NavRow(
                Icons.Default.Person, "Accounts",
                ui.accounts.joinToString(", ") { it.host }.ifBlank { "None" },
            ) { openSheet(SheetKind.Accounts) }
            NavRow(Icons.Default.Key, "SSH key", if (ui.sshPublicKey.isBlank()) "None" else "Added", last = true) { openSheet(SheetKind.SshKey) }
        }

        SectionLabel("App")
        Group {
            NavRow(Icons.Default.DarkMode, "Appearance", pr.theme.replaceFirstChar { it.uppercase() }) { openSheet(SheetKind.Theme) }
            NavRow(Icons.Default.Info, "About", VERSION, last = true) { openSheet(SheetKind.About) }
        }
        Spacer(Modifier.height(LocalNavSpace.current + 16.dp))
    }
}

private const val VERSION = "0.8.0"

private fun interval(min: Int) = if (min < 60) "$min min" else if (min == 60) "hour" else "${min / 60} hours"

// ---------------- Settings sheets ----------------

@Composable
fun AuthorSheet(vm: AppViewModel, ui: UiState, set: (SheetKind?) -> Unit) {
    val p = pal()
    var name by remember { mutableStateOf(ui.prefs.authorName) }
    var email by remember { mutableStateOf(ui.prefs.authorEmail) }
    BottomSheet(
        { set(null) },
        header = { Txt("Commit author", 20, FontWeight.Bold) },
        footer = {
            ActionBtn("Save", Icons.Default.Check, filled = true, modifier = Modifier.fillMaxWidth()) {
                vm.setPrefs(ui.prefs.copy(authorName = name.trim(), authorEmail = email.trim())); set(null)
            }
        },
    ) {
        Field(name, { name = it }, "Name")
        Field(email, { email = it }, "Email")
        Txt("Shown on every commit you make. Projects can use their own.", 12, color = p.muted)
    }
}

@Composable
fun SyncPrefsSheet(vm: AppViewModel, ui: UiState, set: (SheetKind?) -> Unit) {
    val p = pal()
    val pr = ui.prefs
    val steps = listOf(15, 30, 60, 180)
    BottomSheet({ set(null) }, header = { Txt("Auto sync", 20, FontWeight.Bold) }) {
        Group {
            SwitchNavRow(Icons.Default.Sync, "Sync in the background", pr.autoSync) { vm.setPrefs(pr.copy(autoSync = it)) }
            SwitchNavRow(Icons.Default.Wifi, "Wi-Fi only", pr.wifiOnly, last = true) { vm.setPrefs(pr.copy(wifiOnly = it)) }
        }
        Txt("Check every", 13, FontWeight.SemiBold, p.muted)
        Segmented(listOf("15 min", "30 min", "1 hour", "3 hours"), steps.indexOf(pr.intervalMin).coerceAtLeast(0)) {
            vm.setPrefs(pr.copy(intervalMin = steps[it]))
        }
        Txt("Only projects with Auto sync turned on are included", 12, color = p.muted)
    }
}

@Composable
fun AccountsSheet(vm: AppViewModel, ui: UiState, set: (SheetKind?) -> Unit) {
    val p = pal()
    var host by remember { mutableStateOf("github.com") }
    var user by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    BottomSheet({ set(null) }, header = { Txt("Accounts", 20, FontWeight.Bold) }) {
        if (ui.accounts.isNotEmpty()) Group {
            ui.accounts.forEachIndexed { i, a ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(a.host, 15, FontWeight.SemiBold)
                        if (a.user.isNotBlank()) Txt(a.user, 12, color = p.muted)
                    }
                    IconBtn(Icons.Default.Delete, p.danger) { vm.removeAccount(a.host) }
                }
                if (i < ui.accounts.lastIndex) HorizontalDivider(color = p.border)
            }
        }
        Txt("Add an account", 13, FontWeight.SemiBold, p.muted)
        Segmented(listOf("GitHub", "GitLab", "Other"), when (host) { "github.com" -> 0; "gitlab.com" -> 1; else -> 2 }) {
            host = when (it) { 0 -> "github.com"; 1 -> "gitlab.com"; else -> "" }
        }
        Field(host, { host = it }, "Host", mono = true)
        Field(user, { user = it }, "Username")
        Field(token, { token = it }, "Personal access token", password = true)
        ActionBtn(
            "Add account", Icons.Default.Add, filled = true, enabled = host.isNotBlank() && token.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { vm.addAccount(host, user, token); token = ""; user = "" }
    }
}

@Composable
fun SshSheet(vm: AppViewModel, ui: UiState, set: (SheetKind?) -> Unit) {
    BottomSheet({ set(null) }, header = { Txt("SSH key", 20, FontWeight.Bold) }) { SshCard(vm, ui) }
}

@Composable
fun ThemeSheet(vm: AppViewModel, ui: UiState, set: (SheetKind?) -> Unit) {
    val modes = listOf("dark", "light", "system")
    BottomSheet({ set(null) }, header = { Txt("Appearance", 20, FontWeight.Bold) }) {
        Segmented(listOf("Dark", "Light", "System"), modes.indexOf(ui.prefs.theme).coerceAtLeast(0)) {
            vm.setPrefs(ui.prefs.copy(theme = modes[it]))
        }
    }
}

@Composable
fun AboutSheet(set: (SheetKind?) -> Unit) {
    val p = pal()
    BottomSheet({ set(null) }, header = { Txt("GitSYN", 20, FontWeight.Bold) }) {
        Txt("Version $VERSION", 14)
        Txt("A git client for Android", 13, color = p.muted)
    }
}

// ---------------- Project settings ----------------

@Composable
fun RepoSettingsScreen(vm: AppViewModel, ui: UiState, e: RepoEntry, set: (SheetKind?) -> Unit) {
    val p = pal()
    var confirmRemove by remember { mutableStateOf(false) }
    val remotes by produceState(0, e.id) { value = withContext(Dispatchers.IO) { runCatching { More.remotes(e).size - 1 }.getOrDefault(0) } }
    BackHandler { set(null) }
    Column(Modifier.fillMaxSize().background(p.bgApp).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Default.ArrowBack) { set(null) }
            Txt("Project settings", 20, FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                Txt(e.name, 22, FontWeight.Bold, maxLines = 1)
                Txt(e.path, 12, color = p.muted, mono = true, maxLines = 1)
            }

            SectionLabel("Connection")
            Group {
                NavRow(Icons.Default.Cloud, "Remote", shortRemote(e.remoteUrl), mono = true) { set(SheetKind.RemoteEdit(e.id)) }
                val signedIn = if (Ssh.isSshUrl(e.remoteUrl)) "SSH key" else
                    (e.username.ifBlank { "No username" }) + if (vm.hasToken(e)) " · token saved" else ""
                NavRow(Icons.Default.Lock, "Sign in", signedIn) { set(SheetKind.RemoteEdit(e.id)) }
                NavRow(Icons.Default.Dns, "Other remotes", if (remotes > 0) "$remotes" else null, last = true) { set(SheetKind.Remotes(e.id)) }
            }

            SectionLabel("Commits")
            Group {
                NavRow(
                    Icons.Default.Person, "Author",
                    if (e.authorName.isBlank()) "Same as Settings" else e.authorName,
                ) { set(SheetKind.RepoAuthor(e.id)) }
                SwitchNavRow(Icons.Default.Sync, "Auto sync", e.autoSync, last = true) { vm.setRepoAutoSync(e.id, it) }
            }

            SectionLabel("Explore")
            Group {
                NavRow(Icons.Default.Sell, "Tags") { set(SheetKind.Tags(e.id)) }
                NavRow(Icons.Default.BugReport, "Issues and pull requests") { set(SheetKind.Issues(e.id)) }
                NavRow(Icons.Default.RestorePage, "Reflog", last = true) { set(SheetKind.Reflog(e.id)) }
            }

            Spacer(Modifier.height(24.dp))
            Group { NavRow(Icons.Default.Delete, "Remove project", danger = true, chevron = false, last = true) { confirmRemove = true } }
            Spacer(Modifier.height(32.dp))
        }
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

private fun shortRemote(url: String): String =
    Hosts.split(url)?.let { (h, path) -> "$h/$path" } ?: url.ifBlank { "None" }

@Composable
fun RemoteEditSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    var remote by remember(e.id) { mutableStateOf(e.remoteUrl) }
    var user by remember(e.id) { mutableStateOf(e.username) }
    var token by remember(e.id) { mutableStateOf("") }
    BottomSheet(
        { set(SheetKind.Settings(e.id)) },
        header = { Txt("Remote and sign in", 20, FontWeight.Bold) },
        footer = {
            ActionBtn("Save", Icons.Default.Check, filled = true, modifier = Modifier.fillMaxWidth()) {
                vm.saveRepoSettings(e.id, user.trim(), token.ifBlank { null }, e.autoSync, remote, e.authorName, e.authorEmail)
                set(SheetKind.Settings(e.id))
            }
        },
    ) {
        Field(remote, { remote = it }, "URL", mono = true)
        if (!Ssh.isSshUrl(remote)) {
            Field(user, { user = it }, "Username")
            Field(token, { token = it }, "Access token, empty keeps the saved one", password = true)
        }
    }
}

@Composable
fun RepoAuthorSheet(vm: AppViewModel, e: RepoEntry, set: (SheetKind?) -> Unit) {
    val p = pal()
    var name by remember(e.id) { mutableStateOf(e.authorName) }
    var email by remember(e.id) { mutableStateOf(e.authorEmail) }
    BottomSheet(
        { set(SheetKind.Settings(e.id)) },
        header = { Txt("Commit author", 20, FontWeight.Bold) },
        footer = {
            ActionBtn("Save", Icons.Default.Check, filled = true, modifier = Modifier.fillMaxWidth()) {
                vm.saveRepoSettings(e.id, e.username, null, e.autoSync, e.remoteUrl, name, email)
                set(SheetKind.Settings(e.id))
            }
        },
    ) {
        Field(name, { name = it }, "Name")
        Field(email, { email = it }, "Email")
        Txt("Empty uses the author from Settings", 12, color = p.muted)
    }
}
