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

    val density = LocalDensity.current.density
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
                        AnimatedContent(tab, Modifier.fillMaxSize().statusBarsPadding(), transitionSpec = { tabSwitch(targetState > initialState, density) }, label = "tab") { t ->
                            Box(Modifier.fillMaxSize()) {
                                when (t) {
                                    0 -> ReposScreen(vm, ui) { sheet = SheetKind.Clone }
                                    1 -> ActivityScreen(vm, ui)
                                    else -> SettingsScreen(vm, ui) { sheet = it }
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
                            Modifier.onSizeChanged { navHeight = it.height },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val attention = ui.repos.count { r -> needsAttention(ui.statuses[r.id]?.state ?: RepoState.OK) }
                            AnimatedVisibility(attention > 0) {
                                AttentionPin(attention) {
                                    ui.repos.firstOrNull { r -> needsAttention(ui.statuses[r.id]?.state ?: RepoState.OK) }
                                        ?.let { vm.openRepo(it.id) }
                                }
                            }
                            BottomNav(tab) { tab = it }
                        }
                    }
                    AnimatedVisibility(
                        visible = d.repoId != null,
                        enter = pageEnter(true, density),
                        exit = pageExit(false, density),
                    ) { DetailScreen(vm, ui, if (d.repoId != null) d else shownDetail) { sheet = it } }

                    AnimatedVisibility(
                        visible = d.file != null,
                        enter = pageEnter(true, density),
                        exit = pageExit(false, density),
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
val LocalNavSpace = compositionLocalOf { 0.dp }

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

/** Three tabs along the bottom, icon over name. */
@Composable
fun BottomNav(sel: Int, onSel: (Int) -> Unit) {
    val p = pal()
    val items = listOf("Repos" to Icons.Default.Folder, "Activity" to Icons.Default.History, "Settings" to Icons.Default.Settings)
    Column(Modifier.fillMaxWidth().background(p.bgSurface).pointerInput(Unit) {}) {
        HorizontalDivider(color = p.border)
        Row(Modifier.navigationBarsPadding().height(60.dp)) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == sel
                val tint by animateColorAsState(if (on) p.accent else p.muted, label = "navTint")
                Column(
                    Modifier.weight(1f).fillMaxHeight().selectable(selected = on, role = Role.Tab) { onSel(i) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, null, Modifier.size(24.dp), tint = tint)
                    Spacer(Modifier.height(2.dp))
                    Txt(label, 11, if (on) FontWeight.Bold else FontWeight.Medium, tint, maxLines = 1)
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

private fun statusWords(st: RepoStatus): String {
    val parts = mutableListOf<String>()
    when (st.state) {
        RepoState.AUTH -> return "Sign in needed"
        RepoState.CONFLICT -> return "Conflict to resolve"
        RepoState.ERROR -> return st.message ?: "Error"
        else -> {}
    }
    if (st.changes > 0) parts += "${st.changes} ${if (st.changes == 1) "change" else "changes"} not committed"
    if (st.ahead > 0) parts += "${st.ahead} to push"
    if (st.behind > 0) parts += "${st.behind} to pull"
    return parts.joinToString(", ") // nothing to say when synced
}

@Composable
private fun RepoRow(vm: AppViewModel, ui: UiState, r: app.gitsync.data.RepoEntry) {
    val p = pal()
    val st = ui.statuses[r.id] ?: RepoStatus()
    val busy = r.id in ui.busy
    GCard(Modifier.fillMaxWidth(), onClick = { vm.openRepo(r.id) }) {
        // the status colour runs down the left edge instead of a dot
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(if (busy) p.accent else stateColor(st.state, p)))
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.weight(1f, fill = false)) {
                        if (r.owner.isNotBlank()) Txt("${r.owner} / ", 13, color = p.muted, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                        Txt(r.name, 13, FontWeight.SemiBold, maxLines = 1)
                    }
                    BranchChip(r.branch)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(statusWords(st), 12, color = p.muted, maxLines = 1, modifier = Modifier.weight(1f))
                    val meta = listOfNotNull(
                        st.sizeBytes.takeIf { it >= 0 }?.let { android.text.format.Formatter.formatShortFileSize(LocalContext.current, it) },
                        st.lastCommit.takeIf { it > 0 }?.let { ago(it) },
                    ).joinToString("  ·  ")
                    if (meta.isNotEmpty()) Txt(meta, 12, color = p.muted, maxLines = 1)
                    if (busy) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp, color = p.accent)
                }
            }
        }
    }
}

@Composable
fun ReposScreen(vm: AppViewModel, ui: UiState, onAdd: () -> Unit) {
    val p = pal()
    var searching by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    val list = ui.repos.filter { q.isBlank() || "${it.owner}/${it.name}".contains(q, ignoreCase = true) }
    val (attn, ok) = list.partition { needsAttention((ui.statuses[it.id] ?: RepoStatus()).state) || (ui.statuses[it.id]?.let { s -> s.changes > 0 || s.ahead > 0 || s.behind > 0 } ?: false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = LocalNavSpace.current + 8.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("Projects", 28, FontWeight.Bold, modifier = Modifier.weight(1f))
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
        if (searching) item { Box(Modifier.padding(bottom = 8.dp)) { Field(q, { q = it }, "Search projects") } }
        if (list.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("No projects yet", 16, FontWeight.SemiBold)
            }
        }
        if (attn.isNotEmpty()) {
            item { SectionLabel("Needs attention") }
            items(attn, key = { it.id }) { r -> Box(Modifier.padding(bottom = 8.dp)) { RepoRow(vm, ui, r) } }
        }
        if (ok.isNotEmpty()) {
            if (attn.isNotEmpty()) item { SectionLabel("Up to date") }
            items(ok, key = { it.id }) { r -> Box(Modifier.padding(bottom = 8.dp)) { RepoRow(vm, ui, r) } }
        }
    }
}

// ---------------- Activity ----------------

private fun dayLabel(t: Long): String {
    val day = 86_400_000L
    val zone = java.util.TimeZone.getDefault().getOffset(t)
    val d = (t + zone) / day
    val today = (System.currentTimeMillis() + zone) / day
    return when (today - d) {
        0L -> "Today"
        1L -> "Yesterday"
        else -> java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(t))
    }
}

@Composable
fun ActivityScreen(vm: AppViewModel, ui: UiState) {
    val p = pal()
    val clock = remember { java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()) }
    val groups = ui.log.groupBy { dayLabel(it.time) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = LocalNavSpace.current + 8.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("Activity", 28, FontWeight.Bold, modifier = Modifier.weight(1f))
                IconBtn(Icons.Default.Sync) { vm.syncAll() }
                IconBtn(Icons.Default.Delete) { vm.clearLog() }
            }
        }
        if (ui.log.isEmpty()) item { Txt("Nothing yet", 13, color = p.muted, modifier = Modifier.padding(4.dp)) }
        groups.forEach { (day, entries) ->
            item { SectionLabel(day) }
            items(entries) { l ->
                Box(Modifier.padding(bottom = 8.dp)) { GCard(Modifier.fillMaxWidth()) {
                    run {
                        val tint = if (l.ok) p.ok else p.danger
                        val icon = when {
                            !l.ok -> Icons.Default.ErrorOutline
                            l.action.contains("push", true) -> Icons.Default.ArrowUpward
                            l.action.contains("pull", true) || l.action.contains("fetch", true) -> Icons.Default.ArrowDownward
                            else -> Icons.Default.Check
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(p.bgRaised), Alignment.Center) { Icon(icon, null, Modifier.size(18.dp), tint = tint) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row {
                                    Txt(l.repo, 14, FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                                    Txt(" · ${l.action}", 14, color = p.muted, maxLines = 1)
                                }
                                Txt(l.message, 12, color = p.muted, maxLines = 2)
                            }
                            Txt(clock.format(java.util.Date(l.time)), 11, color = p.muted)
                        }
                    }
                } }
            }
        }
    }
}
