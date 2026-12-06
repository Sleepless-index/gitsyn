package app.gitsync.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.animateColorAsState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gitsync.data.RepoState
import app.gitsync.data.RepoStatus
import android.widget.Toast

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GitsyncApp(vm: AppViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val d by vm.detail.collectAsStateWithLifecycle()
    val dark = when (ui.prefs.theme) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf<SheetKind?>(null) }
    val ctx = LocalContext.current
    val storage = rememberStorageAccess()
    val needsSetup = !storage.granted || ui.prefs.repoBase.isBlank()

    LaunchedEffect(ui.toast) {
        ui.toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.clearToast() }
    }
    BackHandler(enabled = !needsSetup && d.repoId != null) { vm.back() }

    // the last open repo / file are kept so they can still be drawn while sliding out
    var shownDetail by remember { mutableStateOf(d) }
    if (d.repoId != null) shownDetail = d
    var shownFile by remember { mutableStateOf(d.file) }
    if (d.file != null) shownFile = d.file

    GitsyncTheme(dark) {
        val p = pal()
        Surface(Modifier.fillMaxSize(), color = p.bgApp, contentColor = p.text) {
            Crossfade(needsSetup, label = "setup") { setup ->
                if (setup) {
                    SetupScreen(storage) { vm.setPrefs(ui.prefs.copy(repoBase = it)) }
                } else Box(Modifier.fillMaxSize()) {
                    // the nav floats over the tabs, so they pad their bottom by however tall it is
                    var navHeight by remember { mutableIntStateOf(0) }
                    val navSpace = with(LocalDensity.current) { navHeight.toDp() }
                    CompositionLocalProvider(LocalNavSpace provides navSpace) {
                        AnimatedContent(tab, Modifier.fillMaxSize().statusBarsPadding(), transitionSpec = { slideFade(targetState > initialState) }, label = "tab") { t ->
                            Box(Modifier.fillMaxSize()) {
                                when (t) {
                                    0 -> ReposScreen(vm, ui) { sheet = SheetKind.Clone }
                                    1 -> ActivityScreen(vm, ui)
                                    else -> SettingsScreen(vm, ui)
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = !WindowInsets.isImeVisible,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) {
                        Column(
                            Modifier.onSizeChanged { navHeight = it.height }.navigationBarsPadding().padding(bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val attention = ui.repos.count { r -> needsAttention(ui.statuses[r.id]?.state ?: RepoState.OK) }
                            AnimatedVisibility(attention > 0) {
                                AttentionPin(attention) {
                                    ui.repos.firstOrNull { r -> needsAttention(ui.statuses[r.id]?.state ?: RepoState.OK) }
                                        ?.let { vm.openRepo(it.id) }
                                }
                            }
                            FloatingNav(tab) { tab = it }
                        }
                    }
                    AnimatedVisibility(
                        visible = d.repoId != null,
                        enter = slideInHorizontally { it } + fadeIn(),
                        exit = slideOutHorizontally { it } + fadeOut(),
                    ) { DetailScreen(vm, ui, if (d.repoId != null) d else shownDetail) { sheet = it } }

                    AnimatedVisibility(
                        visible = d.file != null,
                        enter = slideInVertically { it / 4 } + fadeIn(),
                        exit = slideOutVertically { it / 4 } + fadeOut(),
                    ) {
                        (d.file ?: shownFile)?.let { FileScreen(vm, shownDetail.repoId, it, d.editFile) }
                    }

                    SheetHost(vm, ui, sheet) { sheet = it }

                    CloneHost(vm, ui.prefs.repoBase)
                }
            }
        }
    }
}

/** Height the floating nav (and the attention pin above it) covers. */
private val LocalNavSpace = compositionLocalOf { 0.dp }

/** Reads the clone state itself so progress updates don't recompose the whole app. */
@Composable
private fun CloneHost(vm: AppViewModel, base: String) {
    val clone by vm.clone.collectAsStateWithLifecycle()
    clone?.takeIf { !it.hidden }?.let { CloneDialog(vm, it, base) }
}

@Composable
fun ScreenHeader(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(title, 22, FontWeight.Bold, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
fun AttentionPin(count: Int, onClick: () -> Unit) {
    val p = pal()
    GCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp), onClick) {
        Row(Modifier.height(48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(p.warn, 10)
            Spacer(Modifier.width(10.dp))
            Txt("$count ${if (count == 1) "repo needs" else "repos need"} attention", 13, FontWeight.Medium)
        }
    }
}

/** Icons only; the one you are on opens up to show its name. */
@Composable
fun FloatingNav(sel: Int, onSel: (Int) -> Unit) {
    val p = pal()
    val items = listOf("Repos" to Icons.Default.Folder, "Activity" to Icons.Default.History, "Settings" to Icons.Default.Settings)
    val bar = RoundedCornerShape(32.dp)
    Row(
        Modifier.shadow(12.dp, bar).clip(bar).background(p.bgSurface).border(1.dp, p.borderStrong, bar)
            .pointerInput(Unit) {}.padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { i, (label, icon) ->
            val on = i == sel
            val background by animateColorAsState(if (on) p.accent else Color.Transparent, label = "navBg")
            val tint by animateColorAsState(if (on) Color.White else p.muted, label = "navTint")
            Row(
                Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(background)
                    .selectable(selected = on, role = Role.Tab) { onSel(i) }.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, label, Modifier.size(22.dp), tint = tint)
                AnimatedVisibility(on, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                    Row {
                        Spacer(Modifier.width(8.dp))
                        Txt(label, 13, FontWeight.SemiBold, Color.White, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

fun statusSummary(st: RepoStatus): String {
    val parts = mutableListOf<String>()
    when (st.state) {
        RepoState.AUTH -> parts += "auth needed"
        RepoState.CONFLICT -> parts += "conflict"
        RepoState.ERROR -> parts += "error"
        else -> {}
    }
    if (st.ahead > 0) parts += "↑${st.ahead}"
    if (st.behind > 0) parts += "↓${st.behind}"
    if (st.changes > 0) parts += "${st.changes} changed"
    return parts.joinToString("  ")
}

// ---------------- Repos ----------------

@Composable
fun ReposScreen(vm: AppViewModel, ui: UiState, onAdd: () -> Unit) {
    val p = pal()
    var searching by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    val list = ui.repos.filter { q.isBlank() || "${it.owner}/${it.name}".contains(q, ignoreCase = true) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = LocalNavSpace.current + 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenHeader("Projects") {
                if (ui.cloneHidden) {
                    Box(Modifier.size(44.dp).clip(CircleShape).clickable { vm.showClone() }, Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent)
                    }
                }
                IconBtn(Icons.Default.Search) { searching = !searching; if (!searching) q = "" }
                IconBtn(Icons.Default.Sync) { vm.fetchAll() }
                IconBtn(Icons.Default.Add, onClick = onAdd)
            }
        }
        if (searching) item { Field(q, { q = it }, "Search projects") }
        if (list.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("No projects yet", 16, FontWeight.SemiBold)
            }
        }
        items(list, key = { it.id }) { r ->
            val st = ui.statuses[r.id] ?: RepoStatus()
            GCard(Modifier.animateItem().fillMaxWidth(), onClick = { vm.openRepo(r.id) }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (r.owner.isNotBlank()) Txt("${r.owner} / ", 15, color = p.muted)
                        Txt(r.name, 15, FontWeight.SemiBold, maxLines = 1)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BranchChip(r.branch)
                        Txt(statusSummary(st), 12, color = p.muted, maxLines = 1, modifier = Modifier.weight(1f))
                        if (st.lastCommit > 0) Txt(ago(st.lastCommit), 12, color = p.muted)
                        if (r.id in ui.busy) CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp, color = p.accent)
                        else Dot(stateColor(st.state, p))
                    }
                }
            }
        }
    }
}

// ---------------- Activity ----------------

@Composable
fun ActivityScreen(vm: AppViewModel, ui: UiState) {
    val p = pal()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = LocalNavSpace.current + 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenHeader("Activity") {
                IconBtn(Icons.Default.Sync) { vm.syncAll() }
                IconBtn(Icons.Default.Delete) { vm.clearLog() }
            }
        }
        if (ui.log.isEmpty()) item {
            Txt("Nothing yet", 13, color = p.muted, modifier = Modifier.padding(16.dp))
        }
        items(ui.log) { l ->
            GCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.padding(top = 5.dp)) { Dot(if (l.ok) p.ok else p.danger) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Txt("${l.repo} · ${l.action}", 14, FontWeight.SemiBold, maxLines = 1)
                        Txt(l.message, 12, color = p.muted, maxLines = 4)
                    }
                    Txt(ago(l.time), 11, color = p.muted)
                }
            }
        }
    }
}

// ---------------- Settings ----------------

@Composable
fun SettingsScreen(vm: AppViewModel, ui: UiState) {
    val p = pal()
    val pr = ui.prefs

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Settings")

        GCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Background sync", 15, FontWeight.SemiBold)
                SwitchRow("Auto sync", pr.autoSync, sub = "Commits, pulls and pushes in the background") { vm.setPrefs(pr.copy(autoSync = it)) }
                Txt("Interval", 12, color = p.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60, 180).forEach { m ->
                        Pill(if (m < 60) "${m}m" else "${m / 60}h", pr.intervalMin == m) { vm.setPrefs(pr.copy(intervalMin = m)) }
                    }
                }
                Txt("Android may delay background runs", 11, color = p.muted)
                SwitchRow("Wi-Fi only", pr.wifiOnly) { vm.setPrefs(pr.copy(wifiOnly = it)) }
            }
        }

        GCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Txt("Commit author", 15, FontWeight.SemiBold)
                Field(pr.authorName, { vm.setPrefs(pr.copy(authorName = it)) }, "Name")
                Field(pr.authorEmail, { vm.setPrefs(pr.copy(authorEmail = it)) }, "Email")
                if (pr.authorName.isBlank() || pr.authorEmail.isBlank()) Txt("Until set, commits are signed as Gitsync", 11, color = p.warn)
            }
        }

        AccountsCard(vm, ui)

        SshCard(vm, ui)

        GCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Appearance", 15, FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEach { (k, l) ->
                        Pill(l, pr.theme == k) { vm.setPrefs(pr.copy(theme = k)) }
                    }
                }
            }
        }

        GCard(Modifier.fillMaxWidth()) {
            val toastCtx = LocalContext.current
            val pickBase = rememberFolderPicker { path ->
                if (path != null) vm.setPrefs(pr.copy(repoBase = path))
                else Toast.makeText(toastCtx, BAD_FOLDER, Toast.LENGTH_LONG).show()
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Repository folder", 15, FontWeight.SemiBold)
                Txt(pr.repoBase, 12, color = p.muted, mono = true)
                ActionBtn("Change", Icons.Default.FolderOpen) { pickBase() }
            }
        }

        GCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Txt("About", 15, FontWeight.SemiBold)
                Txt("Gitsync 0.7.0", 12, color = p.muted)
            }
        }
        Spacer(Modifier.height(LocalNavSpace.current))
    }
}

@Composable
private fun AccountsCard(vm: AppViewModel, ui: UiState) {
    val p = pal()
    var host by remember { mutableStateOf("github.com") }
    var user by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    GCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Txt("Accounts", 15, FontWeight.SemiBold)
            ui.accounts.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(a.host, 14, FontWeight.SemiBold)
                        if (a.user.isNotBlank()) Txt(a.user, 12, color = p.muted)
                    }
                    IconBtn(Icons.Default.Delete, p.danger) { vm.removeAccount(a.host) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("GitHub", host == "github.com") { host = "github.com" }
                Pill("GitLab", host == "gitlab.com") { host = "gitlab.com" }
            }
            Field(host, { host = it }, "Host", mono = true)
            Field(user, { user = it }, "Username")
            Field(token, { token = it }, "Personal access token", password = true)
            ActionBtn("Add account", Icons.Default.Add, filled = true, enabled = host.isNotBlank() && token.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                vm.addAccount(host, user, token); token = ""; user = ""
            }
        }
    }
}
