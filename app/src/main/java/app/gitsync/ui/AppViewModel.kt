package app.gitsync.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.gitsync.data.*
import app.gitsync.git.GitOps
import app.gitsync.work.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class UiState(
    val repos: List<RepoEntry> = emptyList(),
    val statuses: Map<String, RepoStatus> = emptyMap(),
    val busy: Set<String> = emptySet(),
    val prefs: Prefs = Prefs(),
    val log: List<LogEntry> = emptyList(),
    val cloning: Boolean = false,
    val toast: String? = null,
)

data class DetailState(
    val repoId: String? = null,
    val tab: Int = 0, // 0 files, 1 commits, 2 changes
    val sub: String = "",
    val files: List<FileItem> = emptyList(),
    val readme: String? = null,
    val meta: RepoMeta? = null,
    val commits: List<CommitItem> = emptyList(),
    val changes: List<ChangeItem> = emptyList(),
    val commit: CommitDetail? = null,
    val loading: Boolean = false,
)

fun parseUrl(url: String): Pair<String, String> {
    val parts = url.trim().removeSuffix("/").removeSuffix(".git").split('/', ':').filter { it.isNotBlank() }
    val name = parts.lastOrNull() ?: "repo"
    val owner = parts.getOrNull(parts.size - 2) ?: ""
    return owner to name
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val authFailed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _ui = MutableStateFlow(UiState(repos = store.repos(), prefs = store.prefs(), log = store.log()))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _d = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _d.asStateFlow()

    init {
        Scheduler.apply(app, store.prefs())
        refreshAll()
    }

    // ---------- small helpers ----------

    private fun repo(id: String) = store.repos().firstOrNull { it.id == id }
    private fun toast(msg: String?) = _ui.update { it.copy(toast = msg) }
    fun clearToast() = toast(null)
    private fun reloadRepos() = _ui.update { it.copy(repos = store.repos()) }

    private fun log(repoName: String, action: String, ok: Boolean, msg: String) {
        store.addLog(LogEntry(System.currentTimeMillis(), repoName, action, ok, msg))
        _ui.update { it.copy(log = store.log()) }
    }

    private fun refreshStatus(e: RepoEntry) {
        val s = try {
            val st = GitOps.status(e)
            if (e.id in authFailed) st.copy(state = RepoState.AUTH) else st
        } catch (t: Throwable) {
            RepoStatus(RepoState.ERROR, message = t.message)
        }
        _ui.update { it.copy(statuses = it.statuses + (e.id to s)) }
    }

    fun defaultBase(): String {
        val app = getApplication<Application>()
        return File(app.getExternalFilesDir(null) ?: app.filesDir, "repos").path
    }

    // ---------- list-level actions ----------

    fun refreshAll() {
        viewModelScope.launch(Dispatchers.IO) { store.repos().forEach { refreshStatus(it) } }
    }

    fun fetchAll() {
        viewModelScope.launch(Dispatchers.IO) {
            for (e in store.repos()) {
                try {
                    GitOps.fetch(e, store.token(e.id)); authFailed.remove(e.id)
                } catch (t: Throwable) {
                    if (GitOps.isAuthError(t)) authFailed.add(e.id)
                }
                refreshStatus(e)
            }
        }
    }

    fun syncAll() = store.repos().forEach { sync(it.id) }

    fun clearLog() {
        store.clearLog(); _ui.update { it.copy(log = emptyList()) }
    }

    // ---------- generic git operation runner ----------

    private fun runOp(id: String, action: String, block: (RepoEntry, String) -> String) {
        val e = repo(id) ?: return
        if (id in _ui.value.busy) return
        _ui.update { it.copy(busy = it.busy + id) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val msg = block(e, store.token(id))
                authFailed.remove(id)
                log(e.name, action, true, msg)
                toast("${e.name}: $msg")
            } catch (t: Throwable) {
                if (GitOps.isAuthError(t)) authFailed.add(id)
                val m = t.message ?: t.javaClass.simpleName
                log(e.name, action, false, m)
                toast("${e.name}: $m")
            } finally {
                reloadRepos()
                refreshStatus(repo(id) ?: e)
                _ui.update { it.copy(busy = it.busy - id) }
                if (_d.value.repoId == id) reloadDetailBlocking()
            }
        }
    }

    fun pull(id: String) = runOp(id, "Pull") { e, t -> GitOps.pull(e, t) }
    fun push(id: String, force: Boolean) =
        runOp(id, if (force) "Force push" else "Push") { e, t -> GitOps.push(e, t, force); "Pushed ${e.branch}" }

    fun fetch(id: String) = runOp(id, "Fetch") { e, t -> GitOps.fetch(e, t); "Fetched" }

    fun sync(id: String) = runOp(id, "Sync") { e, t ->
        val p = _ui.value.prefs
        val m = GitOps.sync(e, t, p.authorName, p.authorEmail)
        store.updateRepo(id) { it.copy(lastSynced = System.currentTimeMillis()) }
        m
    }

    fun commit(id: String, message: String, thenPush: Boolean) = runOp(id, "Commit") { e, t ->
        val p = _ui.value.prefs
        if (!GitOps.commitAll(e, message, p.authorName, p.authorEmail)) "Nothing to commit"
        else if (thenPush) { GitOps.push(e, t, false); "Committed and pushed" }
        else "Committed"
    }

    fun checkout(id: String, branch: String) = runOp(id, "Checkout") { e, _ ->
        GitOps.checkout(e, branch)
        store.updateRepo(id) { it.copy(branch = branch) }
        "Switched to $branch"
    }

    // ---------- clone / add / remove / settings ----------

    fun clone(url: String, name: String, path: String, user: String, token: String) {
        if (url.isBlank()) { toast("Enter a repository URL"); return }
        _ui.update { it.copy(cloning = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(path)
            val existed = dir.exists()
            val (owner, n) = parseUrl(url)
            val nm = name.ifBlank { n }
            try {
                val branch = GitOps.clone(url.trim(), dir, user, token)
                val id = UUID.randomUUID().toString()
                store.setToken(id, token)
                val e = RepoEntry(id, nm, owner, path, url.trim(), branch, user, false, System.currentTimeMillis())
                store.saveRepos(store.repos() + e)
                reloadRepos(); refreshStatus(e)
                log(nm, "Clone", true, "Cloned to $path")
                toast("Cloned $nm")
            } catch (t: Throwable) {
                if (!existed) dir.deleteRecursively()
                log(nm, "Clone", false, t.message ?: "failed")
                toast("Clone failed: ${t.message}")
            } finally {
                _ui.update { it.copy(cloning = false) }
            }
        }
    }

    fun addExisting(path: String, user: String, token: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (branch, url) = GitOps.inspect(File(path))
                val (owner, n) = parseUrl(url.ifBlank { path })
                val id = UUID.randomUUID().toString()
                store.setToken(id, token)
                val e = RepoEntry(id, n, owner, path, url, branch, user)
                store.saveRepos(store.repos() + e)
                reloadRepos(); refreshStatus(e)
                toast("Added $n")
            } catch (t: Throwable) {
                toast("Couldn't add: ${t.message}")
            }
        }
    }

    fun saveRepoSettings(id: String, user: String, token: String?, autoSync: Boolean) {
        store.updateRepo(id) { it.copy(username = user, autoSync = autoSync) }
        if (token != null) { store.setToken(id, token); authFailed.remove(id) }
        reloadRepos()
        refreshAll()
    }

    fun removeRepo(id: String, deleteFiles: Boolean) {
        val e = repo(id) ?: return
        if (_d.value.repoId == id) closeRepo()
        store.saveRepos(store.repos().filter { it.id != id })
        store.dropToken(id)
        reloadRepos()
        if (deleteFiles) viewModelScope.launch(Dispatchers.IO) { File(e.path).deleteRecursively() }
    }

    fun setPrefs(p: Prefs) {
        val old = _ui.value.prefs
        store.savePrefs(p)
        _ui.update { it.copy(prefs = p) }
        if (old.autoSync != p.autoSync || old.intervalMin != p.intervalMin || old.wifiOnly != p.wifiOnly) {
            Scheduler.apply(getApplication(), p)
        }
    }

    // ---------- repo detail ----------

    fun openRepo(id: String) {
        _d.value = DetailState(repoId = id, loading = true)
        viewModelScope.launch(Dispatchers.IO) {
            reloadDetailBlocking(withMeta = true)
            val e = repo(id) ?: return@launch
            try {
                GitOps.fetch(e, store.token(id)); authFailed.remove(id)
            } catch (t: Throwable) {
                if (GitOps.isAuthError(t)) authFailed.add(id)
            }
            refreshStatus(e)
        }
    }

    fun closeRepo() {
        _d.value = DetailState()
        refreshAll()
    }

    fun back() {
        val d = _d.value
        when {
            d.commit != null -> closeCommit()
            d.sub.isNotEmpty() -> up()
            else -> closeRepo()
        }
    }

    fun setTab(i: Int) = _d.update { it.copy(tab = i) }

    fun navigate(name: String) {
        _d.update { it.copy(sub = if (it.sub.isEmpty()) name else it.sub + "/" + name) }
        reloadAsync()
    }

    fun up() {
        _d.update { it.copy(sub = it.sub.substringBeforeLast('/', "")) }
        reloadAsync()
    }

    fun openCommit(sha: String) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { GitOps.commitDetail(e, sha) }
                .onSuccess { c -> _d.update { it.copy(commit = c) } }
                .onFailure { toast("Couldn't load commit: ${it.message}") }
        }
    }

    fun closeCommit() = _d.update { it.copy(commit = null) }

    suspend fun diffFor(path: String): List<String> {
        val e = _d.value.repoId?.let { repo(it) } ?: return emptyList()
        return kotlinx.coroutines.withContext(Dispatchers.IO) { GitOps.workingDiff(e, path) }
    }

    private fun reloadAsync() {
        viewModelScope.launch(Dispatchers.IO) { reloadDetailBlocking() }
    }

    private fun reloadDetailBlocking(withMeta: Boolean = false) {
        val id = _d.value.repoId ?: return
        val e = repo(id) ?: return
        val sub = _d.value.sub
        val files = runCatching { GitOps.files(e, sub) }.getOrDefault(emptyList())
        val readme = runCatching { GitOps.readme(e, sub) }.getOrNull()
        val commits = runCatching { GitOps.log(e, 100) }.getOrDefault(emptyList())
        val changes = runCatching { GitOps.changes(e) }.getOrDefault(emptyList())
        val meta = if (withMeta) runCatching { GitOps.meta(e) }.getOrNull() else _d.value.meta
        _d.update {
            if (it.repoId == id) it.copy(files = files, readme = readme, commits = commits, changes = changes, meta = meta, loading = false)
            else it
        }
    }

    // ---------- working tree edits ----------

    private fun safeName(n: String) = n.trim().replace('/', '_').replace("..", "_")

    fun createItem(name: String, dir: Boolean) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        val n = safeName(name)
        if (n.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val target = File(File(e.path, _d.value.sub), n)
            runCatching { if (dir) target.mkdirs() else { target.parentFile?.mkdirs(); target.createNewFile() } }
                .onFailure { toast("Couldn't create: ${it.message}") }
            // git doesn't track empty dirs; drop a .gitkeep so a new folder can be committed
            if (dir) runCatching { File(target, ".gitkeep").createNewFile() }
            reloadDetailBlocking(); refreshStatus(e)
        }
    }

    fun copyIn(uri: Uri) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val cr = getApplication<Application>().contentResolver
            val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                ?: "upload_${System.currentTimeMillis()}"
            val dest = File(File(e.path, _d.value.sub), safeName(name))
            runCatching { cr.openInputStream(uri)?.use { i -> dest.outputStream().use { o -> i.copyTo(o) } } }
                .onFailure { toast("Upload failed: ${it.message}") }
            reloadDetailBlocking(); refreshStatus(e)
        }
    }
}
