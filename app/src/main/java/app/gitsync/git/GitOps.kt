package app.gitsync.git

import app.gitsync.data.*
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.CreateBranchCommand.SetupUpstreamMode
import org.eclipse.jgit.api.ListBranchCommand.ListMode
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.api.errors.NoHeadException
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.BranchTrackingStatus
import org.eclipse.jgit.lib.FileMode
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.ProgressMonitor
import org.eclipse.jgit.lib.Ref
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.lib.RepositoryState
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.revwalk.RevSort
import org.eclipse.jgit.revwalk.RevTree
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.PathFilter
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Blocking git helpers. Call from Dispatchers.IO only. HTTPS + token auth. */
object GitOps {

    internal fun creds(user: String, token: String) =
        if (token.isBlank()) null
        else UsernamePasswordCredentialsProvider(user.ifBlank { "token" }, token)

    private fun open(e: RepoEntry): Git = Git.open(File(e.path))

    private fun toItem(c: RevCommit) = CommitItem(
        sha = c.name, shortSha = c.name.take(8), message = c.shortMessage,
        author = c.authorIdent.name, time = c.commitTime * 1000L, email = c.authorIdent.emailAddress,
    )

    fun isAuthError(t: Throwable): Boolean {
        var c: Throwable? = t
        while (c != null) {
            val m = c.message?.lowercase().orEmpty()
            if ("not authorized" in m || "auth fail" in m || "authentication" in m || "401" in m || "403" in m || "credentials" in m) return true
            c = c.cause
        }
        return false
    }

    // ---------- clone / open ----------

    fun clone(url: String, dir: File, user: String, token: String, monitor: ProgressMonitor): String {
        if (dir.exists() && !dir.listFiles().isNullOrEmpty()) error("Folder is not empty: ${dir.path}")
        dir.mkdirs()
        Ssh.configure(Git.cloneRepository()).setURI(url).setDirectory(dir)
            .setCredentialsProvider(creds(user, token))
            .setProgressMonitor(monitor).call().use { return it.repository.branch ?: "main" }
    }

    /** For "add existing folder": returns (branch, remoteUrl). */
    fun inspect(dir: File): Pair<String, String> {
        if (!File(dir, ".git").exists()) error("No .git folder in ${dir.path}")
        Git.open(dir).use { g ->
            val url = g.repository.config.getString("remote", "origin", "url").orEmpty()
            return (g.repository.branch ?: "main") to url
        }
    }

    // ---------- status ----------

    fun status(e: RepoEntry): RepoStatus = open(e).use { g ->
        val st = g.status().call()
        val conflicts = st.conflicting.sorted()
        val changes = (st.added + st.changed + st.removed + st.modified + st.missing + st.untracked + st.conflicting).size
        val bts = runCatching { BranchTrackingStatus.of(g.repository, g.repository.branch) }.getOrNull()
        val ahead = bts?.aheadCount ?: 0
        val behind = bts?.behindCount ?: 0
        val state = when {
            conflicts.isNotEmpty() -> RepoState.CONFLICT
            ahead > 0 && behind > 0 -> RepoState.DIVERGED
            changes > 0 -> RepoState.DIRTY
            ahead > 0 -> RepoState.AHEAD
            behind > 0 -> RepoState.BEHIND
            else -> RepoState.OK
        }
        RepoStatus(state, ahead, behind, changes, conflicts, lastCommit = headTime(g.repository))
    }

    private fun headTime(repo: Repository): Long = runCatching {
        val head = repo.resolve("HEAD") ?: return@runCatching 0L
        RevWalk(repo).use { it.parseCommit(head).commitTime * 1000L }
    }.getOrDefault(0L)

    fun changes(e: RepoEntry): List<ChangeItem> = open(e).use { g ->
        val st = g.status().call()
        val out = LinkedHashMap<String, String>()
        st.conflicting.forEach { out.putIfAbsent(it, "conflict") }
        st.added.forEach { out.putIfAbsent(it, "added") }
        st.changed.forEach { out.putIfAbsent(it, "modified") }
        st.modified.forEach { out.putIfAbsent(it, "modified") }
        st.removed.forEach { out.putIfAbsent(it, "deleted") }
        st.missing.forEach { out.putIfAbsent(it, "deleted") }
        st.untracked.forEach { out.putIfAbsent(it, "untracked") }
        out.map { ChangeItem(it.key, it.value) }.sortedBy { it.path }
    }

    // ---------- network ops ----------

    fun fetch(e: RepoEntry, token: String, remote: String = "origin") {
        open(e).use { g ->
            Ssh.configure(g.fetch()).setRemote(remote).setRemoveDeletedRefs(true).setCredentialsProvider(creds(e.username, token)).call()
        }
    }

    fun pull(e: RepoEntry, token: String): String = open(e).use { g ->
        val r = Ssh.configure(g.pull()).setCredentialsProvider(creds(e.username, token)).call()
        val ms = r.mergeResult?.mergeStatus
        when {
            r.isSuccessful -> ms?.toString() ?: "Up to date"
            ms == MergeResult.MergeStatus.CONFLICTING -> "Merge conflicts — resolve in Changes"
            else -> error("Pull failed: ${ms ?: "unknown"}")
        }
    }

    fun push(e: RepoEntry, token: String, force: Boolean, remote: String = "origin") {
        open(e).use { g ->
            val b = g.repository.branch
            val res = Ssh.configure(g.push()).setRemote(remote)
                .setRefSpecs(RefSpec("refs/heads/$b:refs/heads/$b"))
                .setForce(force)
                .setCredentialsProvider(creds(e.username, token)).call()
            for (r in res) for (u in r.remoteUpdates) {
                when (u.status) {
                    RemoteRefUpdate.Status.OK, RemoteRefUpdate.Status.UP_TO_DATE -> {}
                    RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD,
                    RemoteRefUpdate.Status.REJECTED_REMOTE_CHANGED ->
                        error("Rejected: remote has commits you don't have. Pull first, or force push.")
                    else -> error("Push failed: ${u.status} ${u.message.orEmpty()}")
                }
            }
        }
    }

    // ---------- commit / sync ----------

    /** Stages everything (incl. deletions) and commits. Returns false if there was nothing to commit. */
    fun commitAll(e: RepoEntry, message: String, name: String, email: String): Boolean {
        open(e).use { g ->
            if (g.status().call().isClean && g.repository.repositoryState == RepositoryState.SAFE) return false
            g.add().addFilepattern(".").call()
            g.add().addFilepattern(".").setUpdate(true).call()
            val who = PersonIdent(name.ifBlank { "Gitsync" }, email.ifBlank { "gitsync@localhost" })
            g.commit().setMessage(message).setAuthor(who).setCommitter(who).call()
            return true
        }
    }

    /** commit local changes -> pull -> push. Throws on conflicts/auth/rejections. */
    fun sync(e: RepoEntry, token: String, name: String, email: String): String {
        val parts = mutableListOf<String>()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        if (commitAll(e, "Gitsync auto-commit $stamp", name, email)) parts += "committed"
        val pulled = pull(e, token)
        if (pulled.startsWith("Merge conflicts")) error(pulled)
        parts += pulled.lowercase()
        push(e, token, false)
        parts += "pushed"
        return parts.joinToString(" · ")
    }

    // ---------- history ----------

    fun log(e: RepoEntry, max: Int, skip: Int = 0): List<CommitItem> = open(e).use { g ->
        try {
            g.log().setSkip(skip).setMaxCount(max).call().map { toItem(it) }
        } catch (ex: NoHeadException) {
            emptyList()
        }
    }

    /** Commits whose message, author, email or id contain [query]. */
    fun search(e: RepoEntry, query: String, max: Int = 300): List<CommitItem> = open(e).use { g ->
        val q = query.trim().lowercase()
        try {
            g.log().call().asSequence().filter {
                it.fullMessage.lowercase().contains(q) || it.authorIdent.name.lowercase().contains(q) ||
                    it.authorIdent.emailAddress.lowercase().contains(q) || it.name.startsWith(q)
            }.take(max).map { toItem(it) }.toList()
        } catch (ex: NoHeadException) {
            emptyList()
        }
    }

    /** Commits that touched [path]. */
    fun fileLog(e: RepoEntry, path: String, max: Int = 200): List<CommitItem> = open(e).use { g ->
        try {
            g.log().addPath(path).setMaxCount(max).call().map { toItem(it) }
        } catch (ex: NoHeadException) {
            emptyList()
        }
    }

    /** Changes of [sha], or everything that differs between [base] and [sha]. */
    fun commitDetail(e: RepoEntry, sha: String, base: String? = null, title: String? = null): CommitDetail = open(e).use { g ->
        val repo = g.repository
        RevWalk(repo).use { rw ->
            val c = rw.parseCommit(repo.resolve(sha) ?: error("Unknown revision $sha"))
            val parent = if (base != null) rw.parseCommit(repo.resolve(base) ?: error("Unknown revision $base"))
            else c.parents.firstOrNull()?.let { rw.parseCommit(it.id) }
            val out = ByteArrayOutputStream()
            val files = ArrayList<FileDiff>()
            DiffFormatter(out).use { df ->
                df.setRepository(repo)
                df.setDetectRenames(true)
                for (en in df.scan(parent?.tree, c.tree)) {
                    out.reset()
                    df.format(en)
                    val lines = out.toString("UTF-8").lines()
                    val start = lines.indexOfFirst { it.startsWith("@@") }
                    val body = if (start >= 0) lines.drop(start) else listOf("(binary or empty change)")
                    val path = if (en.changeType == DiffEntry.ChangeType.DELETE) en.oldPath else en.newPath
                    val deleted = en.changeType == DiffEntry.ChangeType.DELETE
                    // no text hunks means binary (or empty): keep the object id so an image can be drawn
                    val blob = if (start >= 0) null else (if (deleted) en.oldId else en.newId)
                        ?.takeIf { it.isComplete }?.toObjectId()?.name()?.takeIf { it != ObjectId.zeroId().name() }
                    files += FileDiff(path, body.count { it.startsWith("+") }, body.count { it.startsWith("-") }, body.take(400), blob, deleted)
                }
            }
            CommitDetail(toItem(c), files, title)
        }
    }

    /** Raw content of a git object, or null if it is missing or larger than [max] bytes. */
    fun blob(e: RepoEntry, id: String, max: Long = 25L * 1024 * 1024): ByteArray? = open(e).use { g ->
        runCatching {
            val loader = g.repository.open(ObjectId.fromString(id))
            if (loader.size > max) null else loader.bytes
        }.getOrNull()
    }

    fun workingDiff(e: RepoEntry, path: String): List<String> {
        val f = File(e.path, path)
        val fromGit = runCatching {
            open(e).use { g ->
                val out = ByteArrayOutputStream()
                g.diff().setPathFilter(PathFilter.create(path)).setOutputStream(out).call()
                val lines = out.toString("UTF-8").lines()
                val start = lines.indexOfFirst { it.startsWith("@@") }
                if (start >= 0) lines.drop(start).take(400) else emptyList()
            }
        }.getOrDefault(emptyList())
        if (fromGit.isNotEmpty()) return fromGit
        // untracked / brand-new file: show contents as additions
        return if (f.isFile && f.length() < 200_000) {
            runCatching { f.readLines().take(400).map { "+$it" } }.getOrDefault(listOf("(binary file)"))
        } else listOf("(no textual diff)")
    }

    // ---------- branches ----------

    fun branches(e: RepoEntry): List<BranchItem> = open(e).use { g ->
        RevWalk(g.repository).use { walk ->
            fun time(ref: Ref) = runCatching { walk.parseCommit(ref.objectId).commitTime * 1000L }.getOrDefault(0L)
            val local = g.branchList().call().map { BranchItem(Repository.shortenRefName(it.name), true, time(it)) }
            val names = local.map { it.name }.toSet()
            val remote = g.branchList().setListMode(ListMode.REMOTE).call()
                .map { BranchItem(it.name.removePrefix("refs/remotes/origin/"), false, time(it)) }
                .filter { it.name != "HEAD" && !it.name.startsWith("refs/") && it.name !in names }
            local + remote.distinctBy { it.name }
        }
    }

    fun checkout(e: RepoEntry, name: String) {
        open(e).use { g ->
            val exists = g.repository.findRef("refs/heads/$name") != null
            val cmd = g.checkout().setName(name)
            if (!exists) cmd.setCreateBranch(true).setUpstreamMode(SetupUpstreamMode.TRACK).setStartPoint("origin/$name")
            cmd.call()
        }
    }

    // ---------- working tree ----------

    fun files(e: RepoEntry, sub: String): List<FileItem> {
        val dir = if (sub.isEmpty()) File(e.path) else File(e.path, sub)
        return dir.listFiles().orEmpty()
            .filter { it.name != ".git" }
            .map { FileItem(it.name, it.isDirectory) }
            .sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }

    /**
     * Time of the last commit that touched each entry of [sub]. Filesystem mtimes only say when
     * the file was written by clone/checkout, so history is the source of truth.
     */
    fun fileTimes(e: RepoEntry, sub: String): Map<String, Long> = open(e).use { g ->
        val repo = g.repository
        val head = repo.resolve("HEAD") ?: return@use emptyMap<String, Long>()

        fun dirId(tree: RevTree): ObjectId? {
            if (sub.isEmpty()) return tree.id
            return TreeWalk.forPath(repo, sub, tree)?.use { if (it.getFileMode(0) == FileMode.TREE) it.getObjectId(0) else null }
        }

        fun entries(id: ObjectId?): Map<String, ObjectId> {
            if (id == null) return emptyMap()
            val out = HashMap<String, ObjectId>()
            TreeWalk(repo).use { tw ->
                tw.addTree(id)
                while (tw.next()) out[tw.nameString] = tw.getObjectId(0)
            }
            return out
        }

        val times = HashMap<String, Long>()
        RevWalk(repo).use { walk ->
            RevWalk(repo).use { parents ->
                walk.isRetainBody = false
                parents.isRetainBody = false
                val start = walk.parseCommit(head)
                val remaining = entries(dirId(start.tree)).keys.toHashSet()
                walk.sort(RevSort.COMMIT_TIME_DESC)
                walk.markStart(start)
                for (c in walk) {
                    if (remaining.isEmpty()) break
                    val cur = dirId(c.tree) ?: continue
                    val before = c.parents.map { dirId(parents.parseCommit(it.id).tree) }
                    if (before.any { it == cur }) continue
                    val now = entries(cur)
                    val old = before.map { entries(it) }
                    val changed = remaining.filter { n -> now[n] != null && old.all { it[n] != now[n] } }
                    changed.forEach { times[it] = c.commitTime * 1000L }
                    remaining.removeAll(changed.toSet())
                }
            }
        }
        times
    }

    fun readme(e: RepoEntry, sub: String): String? {
        val dir = if (sub.isEmpty()) File(e.path) else File(e.path, sub)
        val f = dir.listFiles().orEmpty().firstOrNull { it.isFile && it.name.equals("readme.md", ignoreCase = true) } ?: return null
        return runCatching { f.readText().take(200_000) }.getOrNull()
    }

    fun meta(e: RepoEntry): RepoMeta = open(e).use { g ->
        RepoMeta(
            commits = runCatching { g.log().call().count() }.getOrDefault(0),
            branches = runCatching { g.branchList().call().size }.getOrDefault(0),
            tags = runCatching { g.tagList().call().size }.getOrDefault(0),
            sizeBytes = File(e.path).walkTopDown().sumOf { if (it.isFile) it.length() else 0L },
        )
    }
}
