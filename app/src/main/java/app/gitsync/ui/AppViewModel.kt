package app.gitsync.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Process
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.gitsync.data.*
import app.gitsync.git.Avatars
import app.gitsync.git.Console
import app.gitsync.git.FileDoc
import app.gitsync.git.GitActions
import app.gitsync.git.GitOps
import app.gitsync.git.Parts
import app.gitsync.git.RepoFiles
import app.gitsync.git.RepoOpState
import app.gitsync.git.Ssh
import app.gitsync.git.ident
import app.gitsync.work.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.ProgressMonitor
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

data class UiState(
    val repos: List<RepoEntry> = emptyList(),
    val statuses: Map<String, RepoStatus> = emptyMap(),
    val busy: Set<String> = emptySet(),
    val prefs: Prefs = Prefs(),
    val log: List<LogEntry> = emptyList(),
    val cloneHidden: Boolean = false, // a clone is running behind a closed popup
    val sshPublicKey: String = "",
    val accounts: List<app.gitsync.git.Account> = emptyList(),
    val sshBusy: Boolean = false,
    val toast: String? = null,
)

data class DetailState(
    val repoId: String? = null,
    val tab: Int = 0, // 0 files, 1 commits, 2 changes, 3 console
    val sub: String = "",
    val files: List<FileItem> = emptyList(),
    val fileTimes: Map<String, Long>? = null,
    val readme: String? = null,
    val meta: RepoMeta? = null,
    val commits: List<CommitItem> = emptyList(),
    val changes: List<ChangeItem> = emptyList(),
    val commit: CommitDetail? = null,
    val file: FileDoc? = null,
    val opState: RepoOpState = RepoOpState(),
    val console: List<ConsoleEntry> = emptyList(),
    val editFile: Boolean = false, // open straight in the editor
    val loading: Boolean = false,
    val moreCommits: Boolean = true, // older history is still waiting to be loaded
)

data class ConsoleEntry(val command: String, val output: String, val ok: Boolean)

fun parseUrl(url: String): Pair<String, String> {
    val parts = url.trim().removeSuffix("/").removeSuffix(".git").split('/', ':').filter { it.isNotBlank() }
    val name = parts.lastOrNull() ?: "repo"
    val owner = parts.getOrNull(parts.size - 2) ?: ""
    return owner to name
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    @Volatile private var cancelRequested = false
    // slightly below normal priority so indexing a big pack doesn't starve the UI
    private val cloneThread = Executors.newSingleThreadExecutor { r ->
        Thread({ Process.setThreadPriority(6); r.run() }, "clone")
    }.asCoroutineDispatcher()
    private var refreshJob: Job? = null
    private val _clone = MutableStateFlow<CloneUi?>(null)
    /** Kept apart from [ui] so progress ticks only redraw the popup. */
    val clone: StateFlow<CloneUi?> = _clone.asStateFlow()
    private val store = Store(app)
    private val authFailed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _ui = MutableStateFlow(UiState(repos = store.repos(), prefs = store.prefs(), log = store.log()))

    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _d = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _d.asStateFlow()

    init {
        Scheduler.apply(app, store.prefs())
        refreshAll()
        viewModelScope.launch(Dispatchers.IO) {
            val key = runCatching { store.sshPublicKey() }.getOrDefault("")
            val acc = runCatching { store.accounts() }.getOrDefault(emptyList())
            _ui.update { it.copy(sshPublicKey = key, accounts = acc) }
        }
    }

    fun addAccount(host: String, user: String, token: String) {
        val h = host.trim().lowercase().removePrefix("https://").removeSuffix("/")
        val list = store.accounts().filter { it.host != h } + app.gitsync.git.Account(h, user.trim(), token.trim())
        store.saveAccounts(list)
        _ui.update { it.copy(accounts = list) }
    }

    fun removeAccount(host: String) {
        val list = store.accounts().filter { it.host != host }
        store.saveAccounts(list)
        _ui.update { it.copy(accounts = list) }
    }

    suspend fun hostRepos(a: app.gitsync.git.Account) =
        withContext(Dispatchers.IO) { runCatching { app.gitsync.git.Hosts.repos(a) } }

    suspend fun hostIssues(e: RepoEntry, pulls: Boolean, open: Boolean) =
        withContext(Dispatchers.IO) { runCatching { app.gitsync.git.Hosts.issues(e.remoteUrl, store.tokenFor(e), pulls, open) } }

    fun createIssue(e: RepoEntry, title: String, text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { app.gitsync.git.Hosts.createIssue(e.remoteUrl, store.tokenFor(e), title, text) }
                .onSuccess { toast("Issue created") }
                .onFailure { toast("Couldn't create issue: ${it.message}") }
        }
    }

    /** Appends [path] to .gitignore. */
    fun ignore(path: String) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val f = File(e.path, ".gitignore")
                val cur = if (f.exists()) f.readText() else ""
                val line = "/" + path.trimEnd('/')
                if (cur.lines().none { it.trim() == line }) f.writeText(cur + (if (cur.isEmpty() || cur.endsWith("\n")) "" else "\n") + line + "\n")
            }.onSuccess { toast("Added to .gitignore") }.onFailure { toast("Couldn't update .gitignore: ${it.message}") }
            refreshStatus(repo(e.id) ?: e)
            reloadDetailBlocking()
        }
    }

    override fun onCleared() {
        cloneThread.close()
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

    private val sizeMeasured = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Walking a big folder is slow, so reuse a size measured in the last 30 seconds. */
    private fun folderSize(e: RepoEntry): Long {
        val old = _ui.value.statuses[e.id]?.sizeBytes ?: -1L
        val now = System.currentTimeMillis()
        if (old >= 0 && now - (sizeMeasured[e.id] ?: 0L) < 30_000) return old
        sizeMeasured[e.id] = now
        return dirSize(java.io.File(e.path))
    }

    private fun refreshStatus(e: RepoEntry) {
        val s = try {
            val st = GitOps.status(e)
            if (e.id in authFailed) st.copy(state = RepoState.AUTH) else st
        } catch (t: Throwable) {
            RepoStatus(RepoState.ERROR, message = t.message)
        }
        val sized = s.copy(sizeBytes = folderSize(e))
        _ui.update { it.copy(statuses = it.statuses + (e.id to sized)) }
    }

    suspend fun avatar(commit: CommitItem): Bitmap? {
        val e = _d.value.repoId?.let { repo(it) } ?: return null
        return withContext(Dispatchers.IO) {
            Avatars.load(e.remoteUrl, runCatching { store.tokenFor(e) }.getOrDefault(""), commit.sha, commit.email)
        }
    }

    // ---------- list-level actions ----------

    fun refreshAll() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch(Dispatchers.IO) { store.repos().forEach { ensureActive(); refreshStatus(it) } }
    }

    fun fetchAll() {
        viewModelScope.launch(Dispatchers.IO) {
            for (e in store.repos()) {
                try {
                    GitOps.fetch(e, store.tokenFor(e)); authFailed.remove(e.id)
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
                val msg = block(e, store.tokenFor(e))
                syncBranch(id)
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
                sizeMeasured.remove(id) // the operation may have changed what is on disk
                refreshStatus(repo(id) ?: e)
                _ui.update { it.copy(busy = it.busy - id) }
                if (_d.value.repoId == id) reloadDetailBlocking()
            }
        }
    }

    private fun syncBranch(id: String) {
        val e = repo(id) ?: return
        val b = runCatching { GitActions.currentBranch(e) }.getOrNull() ?: return
        if (b != e.branch) store.updateRepo(id) { it.copy(branch = b) }
    }

    private fun author(e: RepoEntry? = null) = _ui.value.prefs.let { ident(e?.nameFor(it) ?: it.authorName, e?.emailFor(it) ?: it.authorEmail) }

    /** Runs any git action against a repo with the stored token and configured author. */
    fun op(id: String, action: String, block: (RepoEntry, String, PersonIdent) -> String) =
        runOp(id, action) { e, t -> block(e, t, author(e)) }

    fun commitFiles(id: String, paths: List<String>, message: String, amend: Boolean, thenPush: Boolean, parts: Map<String, Set<Int>> = emptyMap()) =
        op(id, "Commit") { e, t, who ->
            if (!GitActions.commit(e, paths, message, amend, who, parts)) "Nothing to commit"
            else if (thenPush) { GitOps.push(e, t, false); "Committed and pushed" }
            else if (amend) "Amended" else "Committed"
        }

    fun runConsole(line: String) {
        val id = _d.value.repoId ?: return
        val e = repo(id) ?: return
        if (line.trim() == "clear") { _d.update { it.copy(console = emptyList()) }; return }
        if (id in _ui.value.busy) return
        _ui.update { it.copy(busy = it.busy + id) }
        viewModelScope.launch(Dispatchers.IO) {
            val entry = try {
                val out = Console.run(e, store.tokenFor(e), author(e), line)
                syncBranch(id)
                ConsoleEntry(line, out.take(60_000), true)
            } catch (t: Throwable) {
                ConsoleEntry(line, t.message ?: t.javaClass.simpleName, false)
            }
            _d.update { if (it.repoId == id) it.copy(console = (it.console + entry).takeLast(60)) else it }
            reloadRepos()
            refreshStatus(repo(id) ?: e)
            _ui.update { it.copy(busy = it.busy - id) }
            if (_d.value.repoId == id) reloadDetailBlocking()
        }
    }

    // ---------- SSH key ----------

    private fun sshTask(block: () -> Unit) {
        if (_ui.value.sshBusy) return
        _ui.update { it.copy(sshBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching(block).onFailure { toast("SSH key: ${it.message}") }
            val key = store.sshPublicKey()
            _ui.update { it.copy(sshPublicKey = key, sshBusy = false) }
        }
    }

    fun generateSshKey() = sshTask {
        val (private, public) = Ssh.generate("gitsync")
        store.setSshKey(private, public, "")
    }

    fun importSshKey(key: String, passphrase: String) = sshTask {
        val public = Ssh.publicKey(key, passphrase, "gitsync")
        store.setSshKey(Ssh.normalise(key), public, passphrase)
        toast("Key imported")
    }

    fun deleteSshKey() = sshTask { store.dropSshKey() }

    fun forgetHosts() {
        Ssh.forgetHosts(); toast("Saved hosts cleared")
    }

    fun pull(id: String) = runOp(id, "Pull") { e, t -> GitOps.pull(e, t) }
    fun push(id: String, force: Boolean) =
        runOp(id, if (force) "Force push" else "Push") { e, t -> GitOps.push(e, t, force); "Pushed ${e.branch}" }

    fun fetch(id: String) = runOp(id, "Fetch") { e, t -> GitOps.fetch(e, t); "Fetched" }

    fun sync(id: String) = runOp(id, "Sync") { e, t ->
        val p = _ui.value.prefs
        val m = GitOps.sync(e, t, e.nameFor(p), e.emailFor(p))
        store.updateRepo(id) { it.copy(lastSynced = System.currentTimeMillis()) }
        m
    }

    fun commit(id: String, message: String, thenPush: Boolean) = runOp(id, "Commit") { e, t ->
        val p = _ui.value.prefs
        if (!GitOps.commitAll(e, message, e.nameFor(p), e.emailFor(p))) "Nothing to commit"
        else if (thenPush) { GitOps.push(e, t, false); "Committed and pushed" }
        else "Committed"
    }

    fun checkout(id: String, branch: String) = runOp(id, "Checkout") { e, _ ->
        GitOps.checkout(e, branch)
        store.updateRepo(id) { it.copy(branch = branch) }
        "Switched to $branch"
    }

    // ---------- clone / add / remove / settings ----------

    private fun cloneMonitor() = object : ProgressMonitor {
        private var done = 0
        private var lastEmit = 0L

        private fun emit(force: Boolean, f: (CloneProgress) -> CloneProgress) {
            val now = System.currentTimeMillis()
            if (!force && now - lastEmit < 200) return
            lastEmit = now
            updateClone { c -> c.copy(progress = c.progress?.let(f)) }
        }

        override fun start(totalTasks: Int) {}

        override fun beginTask(title: String, totalWork: Int) {
            done = 0
            val total = if (totalWork == ProgressMonitor.UNKNOWN) 0 else totalWork
            emit(true) { it.copy(stage = title, done = 0, total = total) }
        }

        override fun update(completed: Int) {
            done += completed
            emit(false) { it.copy(done = done) }
        }

        override fun endTask() {
            emit(true) {
                val line = "${it.stage} (${if (it.total > 0) it.total else done})"
                it.copy(done = if (it.total > 0) it.total else done, finished = it.finished + line)
            }
        }

        override fun isCancelled() = cancelRequested
    }

    private fun updateClone(f: (CloneUi) -> CloneUi) {
        _clone.update { c -> c?.let(f) }
        val hidden = _clone.value?.let { it.running && it.hidden } == true
        _ui.update { if (it.cloneHidden == hidden) it else it.copy(cloneHidden = hidden) }
    }

    private fun setClone(c: CloneUi?) {
        _clone.value = c
        updateClone { it }
        if (c == null) _ui.update { it.copy(cloneHidden = false) }
    }

    /** Opens the clone popup, or brings back the one already running. */
    fun prepareClone(url: String, name: String, user: String, token: String, destination: String? = null) {
        if (_clone.value?.running == true) { toast("A clone is already running"); showClone(); return }
        setClone(CloneUi(url.trim(), name, user, token))
        if (destination != null) startClone(destination)
    }

    fun showClone() = updateClone { it.copy(hidden = false) }
    fun hideClone() = updateClone { it.copy(hidden = true) }
    fun dismissClone() = setClone(null)

    fun cancelClone() {
        cancelRequested = true
        updateClone { it.copy(cancelling = true) }
    }

    fun startClone(path: String) {
        val c = _clone.value ?: return
        if (c.running) return
        cancelRequested = false
        updateClone { it.copy(progress = CloneProgress(c.name, path), error = null, cancelling = false) }
        viewModelScope.launch(cloneThread) {
            val dir = File(path)
            val existed = dir.exists()
            val wasEmpty = existed && dir.list()?.isEmpty() == true
            // only remove what this clone created
            fun cleanUp() {
                if (!existed) dir.deleteRecursively()
                else if (wasEmpty) dir.listFiles()?.forEach { it.deleteRecursively() }
            }
            try {
                val branch = GitOps.clone(c.url, dir, c.user, c.token, cloneMonitor())
                if (cancelRequested) error("Cancelled")
                val id = UUID.randomUUID().toString()
                store.setToken(id, c.token)
                val e = RepoEntry(id, c.name, parseUrl(c.url).first, path, c.url, branch, c.user, false, System.currentTimeMillis())
                store.saveRepos(store.repos() + e)
                reloadRepos()
                log(c.name, "Clone", true, "Cloned to $path")
                if (_clone.value?.hidden == true) { dismissClone(); toast("Cloned ${c.name}") }
                else updateClone { it.copy(doneId = id) }
                // the first status of a big repo is slow; don't hold the popup for it
                launch(Dispatchers.IO) { refreshStatus(e) }
            } catch (t: Throwable) {
                cleanUp()
                if (cancelRequested) {
                    log(c.name, "Clone", false, "Cancelled")
                    dismissClone()
                } else {
                    val m = t.message ?: t.javaClass.simpleName
                    log(c.name, "Clone", false, m)
                    updateClone { it.copy(error = m, hidden = false) }
                }
            }
        }
    }

    /** `git init` in a folder, optionally pointing origin somewhere. */
    fun addNew(path: String, remote: String, user: String, token: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                GitActions.init(File(path), remote.trim())
                addExisting(path, user, token)
            } catch (t: Throwable) {
                toast("Couldn't create: ${t.message}")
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

    fun hasToken(e: RepoEntry): Boolean = store.tokenFor(e).isNotBlank()

    fun setRepoAutoSync(id: String, on: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { store.updateRepo(id) { it.copy(autoSync = on) }; reloadRepos() }
    }

    fun saveRepoSettings(id: String, user: String, token: String?, autoSync: Boolean, remote: String, name: String = "", email: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val e = repo(id) ?: return@launch
            val url = remote.trim()
            if (url.isNotEmpty() && url != e.remoteUrl) {
                runCatching { GitActions.setRemote(e, url) }
                    .onSuccess { store.updateRepo(id) { it.copy(remoteUrl = url, owner = parseUrl(url).first) } }
                    .onFailure { toast("Couldn't set remote: ${it.message}") }
            }
            store.updateRepo(id) { it.copy(username = user, autoSync = autoSync, authorName = name.trim(), authorEmail = email.trim()) }
            if (token != null) { store.setToken(id, token); authFailed.remove(id) }
            reloadRepos()
            refreshAll()
        }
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

    fun navigate(name: String) = goTo(_d.value.sub.let { if (it.isEmpty()) name else "$it/$name" })

    fun up() = goTo(_d.value.sub.substringBeforeLast('/', ""))

    /** Listing and path change together so the folder transition never shows stale rows. */
    fun goTo(sub: String) {
        val id = _d.value.repoId ?: return
        val e = repo(id) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val files = runCatching { GitOps.files(e, sub) }.getOrDefault(emptyList())
            val readme = runCatching { GitOps.readme(e, sub) }.getOrNull()
            _d.update { if (it.repoId == id) it.copy(sub = sub, files = files, readme = readme, fileTimes = null) else it }
            val times = runCatching { GitOps.fileTimes(e, sub) }.getOrDefault(emptyMap())
            _d.update { if (it.repoId == id && it.sub == sub) it.copy(fileTimes = times) else it }
        }
    }

    // ---------- file viewer / editor ----------

    /** Opens a file by its path from the repo root (used by the file tree). */
    fun openPath(rel: String, edit: Boolean = false) = load(rel, edit)

    /** Jumps to a folder from the file tree, leaving any commit view. */
    fun showFolder(path: String) {
        _d.update { it.copy(tab = 0, commit = null) }
        goTo(path)
    }

    fun openFile(name: String, edit: Boolean = false) = load(_d.value.sub.let { if (it.isEmpty()) name else "$it/$name" }, edit)

    private fun load(rel: String, edit: Boolean) {
        val id = _d.value.repoId ?: return
        val e = repo(id) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { RepoFiles.load(e.path, rel) }
                .onSuccess { doc -> _d.update { if (it.repoId == id) it.copy(file = doc, editFile = edit) else it } }
                .onFailure { toast("Couldn't open: ${it.message}") }
        }
    }

    fun closeFile() = _d.update { it.copy(file = null, editFile = false) }

    /** Returns false without writing if the file changed on disk since it was opened. */
    suspend fun saveFile(doc: FileDoc, text: String, overwrite: Boolean): Boolean = withContext(Dispatchers.IO) {
        val id = _d.value.repoId ?: return@withContext true
        val e = repo(id) ?: return@withContext true
        try {
            val saved = RepoFiles.save(e.path, doc, text, overwrite) ?: return@withContext false
            _d.update { if (it.repoId == id) it.copy(file = saved, editFile = false) else it }
            toast("Saved")
            refreshStatus(e)
            reloadAsync()
        } catch (t: Throwable) {
            toast("Couldn't save: ${t.message}")
        }
        true
    }

    /** Content of a git object of the open repo, for showing images that were part of a commit. */
    suspend fun blobBytes(id: String): ByteArray? {
        val e = _d.value.repoId?.let { repo(it) } ?: return null
        return withContext(Dispatchers.IO) { GitOps.blob(e, id) }
    }

    suspend fun hunks(path: String): List<Hunk> {
        val e = _d.value.repoId?.let { repo(it) } ?: return emptyList()
        return withContext(Dispatchers.IO) { runCatching { Parts.hunks(e, path) }.getOrDefault(emptyList()) }
    }

    suspend fun searchCommits(query: String): List<CommitItem> {
        val e = _d.value.repoId?.let { repo(it) } ?: return emptyList()
        return withContext(Dispatchers.IO) { runCatching { GitOps.search(e, query) }.getOrDefault(emptyList()) }
    }

    /** Opens the changes of [sha], or what differs between [base] and [sha]. */
    fun openCommit(sha: String, base: String? = null, title: String? = null) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { GitOps.commitDetail(e, sha, base, title) }
                .onSuccess { c -> _d.update { it.copy(commit = c) } }
                .onFailure { toast("Couldn't load commit: ${it.message}") }
        }
    }

    fun closeCommit() = _d.update { it.copy(commit = null) }

    @Volatile private var loadingMore = false

    /** Appends the next page of older commits. */
    fun loadMoreCommits() {
        val id = _d.value.repoId ?: return
        val e = repo(id) ?: return
        if (loadingMore || !_d.value.moreCommits) return
        loadingMore = true
        viewModelScope.launch(Dispatchers.IO) {
            val have = _d.value.commits.size
            val page = runCatching { GitOps.log(e, 100, have) }.getOrNull()
            _d.update {
                if (it.repoId != id || page == null) it
                else it.copy(commits = it.commits + page.filter { c -> it.commits.none { o -> o.sha == c.sha } }, moreCommits = page.size >= 100)
            }
            loadingMore = false
        }
    }

    suspend fun diffFor(path: String): List<String> {
        val e = _d.value.repoId?.let { repo(it) } ?: return emptyList()
        return withContext(Dispatchers.IO) { GitOps.workingDiff(e, path) }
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
        val want = maxOf(100, _d.value.commits.size)
        val commits = runCatching { GitOps.log(e, want) }.getOrDefault(emptyList())
        val changes = runCatching { GitOps.changes(e) }.getOrDefault(emptyList())
        val op = runCatching { GitActions.opState(e) }.getOrDefault(RepoOpState())
        val meta = if (withMeta) runCatching { GitOps.meta(e) }.getOrNull() else _d.value.meta
        _d.update {
            if (it.repoId == id && it.sub == sub) it.copy(files = files, readme = readme, commits = commits, moreCommits = commits.size >= want, changes = changes, meta = meta, opState = op, loading = false)
            else it
        }
        // walking history can take a while on big repos, so the listing is shown first
        val times = runCatching { GitOps.fileTimes(e, sub) }.getOrDefault(emptyMap())
        _d.update { if (it.repoId == id && it.sub == sub) it.copy(fileTimes = times) else it }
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
            if (!dir && target.isFile) openFile(n, edit = true)
        }
    }

    fun copyIn(uris: List<Uri>) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        if (uris.isEmpty()) return
        // fixed up front so browsing elsewhere mid-copy doesn't scatter the files
        val folder = File(e.path, _d.value.sub)
        viewModelScope.launch(Dispatchers.IO) {
            val cr = getApplication<Application>().contentResolver
            val taken = HashSet<String>()
            var failed = 0
            uris.forEachIndexed { i, uri ->
                runCatching {
                    val shown = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        ?: "upload_${System.currentTimeMillis()}_$i"
                    var name = safeName(shown)
                    // two picks can share a name when they come from different folders
                    if (!taken.add(name)) name = "${i}_$name".also { taken.add(it) }
                    val input = cr.openInputStream(uri) ?: error("Can't read $name")
                    input.use { from -> File(folder, name).outputStream().use { from.copyTo(it) } }
                }.onFailure { failed++ }
            }
            val ok = uris.size - failed
            if (failed > 0) toast("Uploaded $ok, $failed failed")
            else if (ok > 1) toast("Uploaded $ok files")
            reloadDetailBlocking(); refreshStatus(e)
        }
    }

    // ---------- file management ----------

    /** Resolves [rel] inside the project, refusing the .git folder and anything that leaves the project. */
    private fun inside(e: RepoEntry, rel: String): File {
        val base = File(e.path).canonicalFile
        val f = File(base, rel).canonicalFile
        require(f.path.startsWith(base.path + File.separator)) { "Not inside the project" }
        require(f.relativeTo(base).path.split(File.separatorChar).none { it.equals(".git", true) }) { "The .git folder is off limits" }
        return f
    }

    private fun relocate(rel: String, destFolder: String, newName: String, done: String) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val from = inside(e, rel)
                val name = safeName(newName)
                require(name.isNotEmpty()) { "Enter a name" }
                val folder = if (destFolder.isEmpty()) File(e.path).canonicalFile else inside(e, destFolder)
                require(folder.isDirectory || !folder.exists()) { "That destination is a file" }
                val to = File(folder, name)
                require(!to.exists()) { "$name already exists there" }
                require(!to.canonicalPath.startsWith(from.canonicalPath + File.separator)) { "Can't move a folder into itself" }
                folder.mkdirs()
                if (!from.renameTo(to)) { from.copyRecursively(to); from.deleteRecursively() }
                toast(done)
            } catch (t: Throwable) {
                toast("Couldn't do that: ${t.message}")
            }
            reloadDetailBlocking(); refreshStatus(e)
        }
    }

    fun renameItem(rel: String, newName: String) = relocate(rel, rel.substringBeforeLast('/', ""), newName, "Renamed")
    fun moveItem(rel: String, folder: String) = relocate(rel, folder.trim('/'), rel.substringAfterLast('/'), "Moved")

    fun deleteItem(rel: String) {
        val e = _d.value.repoId?.let { repo(it) } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                inside(e, rel).deleteRecursively()
                toast("Deleted ${rel.substringAfterLast('/')}")
            } catch (t: Throwable) {
                toast("Couldn't delete: ${t.message}")
            }
            reloadDetailBlocking(); refreshStatus(e)
        }
    }
}

/** Total bytes of the files under [dir], without following symlinks; -1 if it can't be read. */
private fun dirSize(dir: java.io.File): Long = runCatching {
    if (!dir.isDirectory) return@runCatching -1L
    var total = 0L
    java.nio.file.Files.walkFileTree(dir.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
        override fun visitFile(file: java.nio.file.Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
            if (attrs.isRegularFile) total += attrs.size()
            return java.nio.file.FileVisitResult.CONTINUE
        }
        override fun visitFileFailed(file: java.nio.file.Path, exc: java.io.IOException) = java.nio.file.FileVisitResult.CONTINUE
    })
    total
}.getOrDefault(-1L)
