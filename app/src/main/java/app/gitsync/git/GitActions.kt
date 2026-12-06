package app.gitsync.git

import app.gitsync.data.RepoEntry
import org.eclipse.jgit.api.CheckoutCommand
import org.eclipse.jgit.api.CherryPickResult
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.api.RebaseCommand
import org.eclipse.jgit.api.RebaseResult
import org.eclipse.jgit.api.ResetCommand.ResetType
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.lib.RepositoryState
import org.eclipse.jgit.patch.Patch
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class StashItem(val index: Int, val message: String)

data class RepoOpState(val merging: Boolean = false, val rebasing: Boolean = false, val picking: Boolean = false) {
    val active get() = merging || rebasing || picking
}

fun ident(name: String, email: String) = PersonIdent(name.ifBlank { "Gitsync" }, email.ifBlank { "gitsync@localhost" })

/** The rest of everyday git. Blocking; call from Dispatchers.IO only. */
object GitActions {
    private fun <T> git(e: RepoEntry, block: (Git) -> T): T = Git.open(File(e.path)).use(block)

    private fun resolve(r: Repository, rev: String) =
        r.resolve("$rev^{commit}") ?: error("Unknown revision: $rev")

    private fun commitOf(r: Repository, rev: String): RevCommit = RevWalk(r).use { it.parseCommit(resolve(r, rev)) }

    /** JGit reads the committer from config, so make sure the app's author is what gets used. */
    private fun setUser(r: Repository, who: PersonIdent) {
        r.config.setString("user", null, "name", who.name)
        r.config.setString("user", null, "email", who.emailAddress)
        r.config.save()
    }

    private fun ensureUser(r: Repository, who: PersonIdent) {
        if (r.config.getString("user", null, "name") == null) setUser(r, who)
    }

    fun currentBranch(e: RepoEntry): String = git(e) { it.repository.branch ?: e.branch }

    fun opState(e: RepoEntry): RepoOpState = git(e) {
        val s = it.repository.repositoryState
        RepoOpState(
            merging = s == RepositoryState.MERGING || s == RepositoryState.MERGING_RESOLVED,
            rebasing = s.isRebasing,
            picking = s == RepositoryState.CHERRY_PICKING || s == RepositoryState.CHERRY_PICKING_RESOLVED ||
                s == RepositoryState.REVERTING || s == RepositoryState.REVERTING_RESOLVED,
        )
    }

    // ---------- repository / remote ----------

    fun init(dir: File, remoteUrl: String) {
        require(!File(dir, ".git").exists()) { "Already a repository" }
        Git.init().setDirectory(dir).call().use { g ->
            g.repository.updateRef(Constants.HEAD).link("refs/heads/main")
        }
        if (remoteUrl.isNotBlank()) setRemoteAt(dir, remoteUrl)
    }

    fun remoteUrl(e: RepoEntry): String = git(e) { it.repository.config.getString("remote", "origin", "url").orEmpty() }

    fun setRemote(e: RepoEntry, url: String) = setRemoteAt(File(e.path), url)

    private fun setRemoteAt(dir: File, url: String) {
        Git.open(dir).use { g ->
            val c = g.repository.config
            c.setString("remote", "origin", "url", url.trim())
            if (c.getString("remote", "origin", "fetch") == null)
                c.setString("remote", "origin", "fetch", "+refs/heads/*:refs/remotes/origin/*")
            val b = g.repository.branch
            if (c.getString("branch", b, "remote") == null) {
                c.setString("branch", b, "remote", "origin")
                c.setString("branch", b, "merge", "refs/heads/$b")
            }
            c.save()
        }
    }

    // ---------- branches ----------

    fun createBranch(e: RepoEntry, name: String, start: String = Constants.HEAD): String = git(e) { g ->
        require(Repository.isValidRefName("refs/heads/$name")) { "Invalid branch name" }
        g.checkout().setCreateBranch(true).setName(name).setStartPoint(commitOf(g.repository, start)).call()
        "Created $name"
    }

    fun deleteBranch(e: RepoEntry, name: String, force: Boolean): String = git(e) { g ->
        g.branchDelete().setBranchNames(name).setForce(force).call()
        "Deleted $name"
    }

    fun merge(e: RepoEntry, rev: String, who: PersonIdent): String = git(e) { g ->
        ensureUser(g.repository, who)
        val ref = g.repository.findRef(rev)
        val cmd = g.merge()
        if (ref != null) cmd.include(ref) else cmd.include(resolve(g.repository, rev))
        val r = cmd.call()
        when {
            r.mergeStatus == MergeResult.MergeStatus.CONFLICTING -> "Merge conflicts — resolve in Changes"
            r.mergeStatus.isSuccessful -> r.mergeStatus.toString()
            else -> error("Merge failed: ${r.mergeStatus}")
        }
    }

    private fun describe(r: RebaseResult) = when (r.status) {
        RebaseResult.Status.OK, RebaseResult.Status.FAST_FORWARD -> "Rebased"
        RebaseResult.Status.UP_TO_DATE -> "Up to date"
        RebaseResult.Status.ABORTED -> "Rebase aborted"
        RebaseResult.Status.STOPPED, RebaseResult.Status.CONFLICTS -> "Rebase conflicts — resolve in Changes"
        RebaseResult.Status.UNCOMMITTED_CHANGES -> error("Commit or stash your changes first")
        else -> if (r.status.isSuccessful) r.status.toString() else error("Rebase failed: ${r.status}")
    }

    fun rebase(e: RepoEntry, onto: String, who: PersonIdent): String = git(e) { g ->
        ensureUser(g.repository, who)
        describe(g.rebase().setUpstream(resolve(g.repository, onto)).call())
    }

    fun pullRebase(e: RepoEntry, token: String, who: PersonIdent): String = git(e) { g ->
        ensureUser(g.repository, who)
        val r = Ssh.configure(g.pull()).setRebase(true).setCredentialsProvider(GitOps.creds(e.username, token)).call()
        r.rebaseResult?.let { describe(it) } ?: "Pulled"
    }

    fun continueRebase(e: RepoEntry): String = git(e) { describe(it.rebase().setOperation(RebaseCommand.Operation.CONTINUE).call()) }

    /** Abandons a merge, rebase, cherry-pick or revert in progress. */
    fun abort(e: RepoEntry): String = git(e) { g ->
        val r = g.repository
        if (r.repositoryState.isRebasing) describe(g.rebase().setOperation(RebaseCommand.Operation.ABORT).call())
        else {
            r.writeMergeCommitMsg(null)
            r.writeMergeHeads(null)
            r.writeCherryPickHead(null)
            r.writeRevertHead(null)
            g.reset().setMode(ResetType.HARD).call()
            "Aborted"
        }
    }

    // ---------- history rewriting ----------

    fun reset(e: RepoEntry, rev: String, mode: String): String = git(e) { g ->
        val type = when (mode) { "soft" -> ResetType.SOFT; "hard" -> ResetType.HARD; else -> ResetType.MIXED }
        val id = resolve(g.repository, rev)
        g.reset().setMode(type).setRef(id.name).call()
        "Reset ($mode) to ${id.name.take(8)}"
    }

    fun revert(e: RepoEntry, rev: String, who: PersonIdent): String = git(e) { g ->
        ensureUser(g.repository, who)
        val c = commitOf(g.repository, rev)
        require(c.parentCount == 1) { "Can't revert a merge or root commit" }
        val cmd = g.revert().include(c)
        if (cmd.call() != null) "Reverted ${c.name.take(8)}"
        else if (cmd.failingResult == null) "Revert conflicts — resolve in Changes"
        else error("Revert failed: commit or stash your changes first")
    }

    fun cherryPick(e: RepoEntry, rev: String, who: PersonIdent): String = git(e) { g ->
        ensureUser(g.repository, who)
        val c = commitOf(g.repository, rev)
        require(c.parentCount == 1) { "Can't cherry-pick a merge or root commit" }
        val r = g.cherryPick().include(c).call()
        when (r.status) {
            CherryPickResult.CherryPickStatus.OK -> "Cherry-picked ${c.name.take(8)}"
            CherryPickResult.CherryPickStatus.CONFLICTING -> "Cherry-pick conflicts — resolve in Changes"
            else -> error("Cherry-pick failed: commit or stash your changes first")
        }
    }

    // ---------- stash ----------

    fun stash(e: RepoEntry, message: String, who: PersonIdent): String = git(e) { g ->
        ensureUser(g.repository, who)
        val cmd = g.stashCreate().setIncludeUntracked(true).setPerson(who)
        if (message.isNotBlank()) cmd.setWorkingDirectoryMessage(message)
        if (cmd.call() == null) "Nothing to stash" else "Stashed"
    }

    fun stashes(e: RepoEntry): List<StashItem> = git(e) { g ->
        g.stashList().call().mapIndexed { i, c -> StashItem(i, c.shortMessage) }
    }

    fun stashApply(e: RepoEntry, index: Int, drop: Boolean): String = git(e) { g ->
        g.stashApply().setStashRef("stash@{$index}").call()
        if (drop) g.stashDrop().setStashRef(index).call()
        if (drop) "Popped stash" else "Applied stash"
    }

    fun stashDrop(e: RepoEntry, index: Int): String = git(e) { it.stashDrop().setStashRef(index).call(); "Dropped stash" }

    // ---------- tags ----------

    fun tags(e: RepoEntry): List<String> = git(e) { g -> g.tagList().call().map { Repository.shortenRefName(it.name) }.sortedDescending() }

    fun createTag(e: RepoEntry, name: String, rev: String = Constants.HEAD): String = git(e) { g ->
        require(Repository.isValidRefName("refs/tags/$name")) { "Invalid tag name" }
        g.tag().setName(name).setObjectId(commitOf(g.repository, rev)).setAnnotated(false).call()
        "Tagged $name"
    }

    fun deleteTag(e: RepoEntry, name: String): String = git(e) { it.tagDelete().setTags(name).call(); "Deleted tag $name" }

    fun pushTags(e: RepoEntry, token: String): String = git(e) { g ->
        val res = Ssh.configure(g.push()).setRemote("origin").setPushTags()
            .setCredentialsProvider(GitOps.creds(e.username, token)).call()
        for (r in res) for (u in r.remoteUpdates) {
            if (u.status != RemoteRefUpdate.Status.OK && u.status != RemoteRefUpdate.Status.UP_TO_DATE)
                error("Tag push failed: ${u.status}")
        }
        "Tags pushed"
    }

    fun deleteRemoteBranch(e: RepoEntry, token: String, name: String): String = git(e) { g ->
        Ssh.configure(g.push()).setRemote("origin").setRefSpecs(RefSpec(":refs/heads/$name"))
            .setCredentialsProvider(GitOps.creds(e.username, token)).call()
        "Deleted origin/$name"
    }

    // ---------- staging / working tree ----------

    private fun stage(g: Git, path: String) {
        if (File(g.repository.workTree, path).exists()) g.add().addFilepattern(path).call()
        else g.rm().setCached(true).addFilepattern(path).call()
    }

    /** Commits just [paths] (everything while a merge is being concluded). */
    fun commit(
        e: RepoEntry, paths: List<String>, message: String, amend: Boolean, who: PersonIdent,
        parts: Map<String, Set<Int>> = emptyMap(),
    ): Boolean = git(e) { g ->
        val state = g.repository.repositoryState
        val concluding = state != RepositoryState.SAFE
        require(g.status().call().conflicting.isEmpty()) { "Resolve conflicts first" }
        if (paths.isEmpty() && !amend && !concluding) return@git false
        // start from HEAD so only the selected files end up in the commit
        if (!concluding && g.repository.resolve(Constants.HEAD) != null) g.reset().setMode(ResetType.MIXED).call()
        paths.forEach { p -> parts[p]?.let { Parts.stage(g, p, it) } ?: stage(g, p) }
        val cmd = g.commit().setCommitter(who).setAmend(amend)
        if (message.isNotBlank()) cmd.setMessage(message)
        else if (amend) cmd.setMessage(commitOf(g.repository, Constants.HEAD).fullMessage)
        else cmd.setMessage(g.repository.readMergeCommitMsg() ?: error("Enter a commit message"))
        if (!amend) cmd.setAuthor(who)
        cmd.call()
        true
    }

    fun discard(e: RepoEntry, paths: List<String>): String = git(e) { g ->
        val head = g.repository.resolve("HEAD^{tree}")
        for (p in paths) {
            val inHead = head != null && org.eclipse.jgit.treewalk.TreeWalk.forPath(g.repository, p, head)?.also { it.close() } != null
            if (head != null) g.reset().addPath(p).call()
            if (inHead) g.checkout().setStartPoint(Constants.HEAD).addPath(p).call()
            else {
                if (head == null) runCatching { g.rm().setCached(true).addFilepattern(p).call() }
                File(g.repository.workTree, p).deleteRecursively()
            }
        }
        "Discarded ${paths.size} ${if (paths.size == 1) "file" else "files"}"
    }

    /** Resolves a conflicted file with our or their version. */
    fun takeSide(e: RepoEntry, path: String, ours: Boolean): String = git(e) { g ->
        val wanted = if (ours) 2 else 3
        val index = g.repository.readDirCache()
        val present = (0 until index.entryCount).map { index.getEntry(it) }.any { it.pathString == path && it.stage == wanted }
        if (present) {
            g.checkout().setStage(if (ours) CheckoutCommand.Stage.OURS else CheckoutCommand.Stage.THEIRS).addPath(path).call()
            g.add().addFilepattern(path).call()
        } else {
            // that side deleted the file
            File(g.repository.workTree, path).delete()
            g.rm().addFilepattern(path).call()
        }
        "Resolved $path"
    }

    fun markResolved(e: RepoEntry, path: String): String = git(e) { stage(it, path); "Resolved $path" }

    // ---------- patches ----------

    /** `git apply`: changes the working tree, all files or none. Returns the touched paths. */
    fun apply(e: RepoEntry, patch: ByteArray): List<String> = git(e) { applyTo(it, patch) }

    private fun patchPaths(patch: ByteArray): List<String> {
        val p = Patch().apply { parse(patch.inputStream()) }
        require(p.files.isNotEmpty()) { "No changes found in patch" }
        val paths = p.files.flatMap { listOf(it.oldPath, it.newPath) }.filter { it != DiffEntry.DEV_NULL }.distinct()
        for (path in paths) {
            val parts = path.split('/')
            require(!path.startsWith("/") && ".." !in parts && parts.none { it.equals(".git", ignoreCase = true) }) { "Unsafe path in patch: $path" }
        }
        return paths
    }

    private fun applyTo(g: Git, patch: ByteArray): List<String> {
        val paths = patchPaths(patch)
        val root = g.repository.workTree
        val backup = paths.associateWith { p -> File(root, p).takeIf { it.isFile }?.readBytes() }
        try {
            g.apply().setPatch(patch.inputStream()).call()
        } catch (t: Throwable) {
            backup.forEach { (p, bytes) ->
                val f = File(root, p)
                if (bytes == null) f.delete() else { f.parentFile?.mkdirs(); f.writeBytes(bytes) }
            }
            error("Patch does not apply: ${t.message}")
        }
        return paths
    }

    /** `git am`: applies a mailbox of format-patch commits, keeping author, date and message. */
    fun am(e: RepoEntry, mbox: ByteArray, committer: PersonIdent): String = git(e) { g ->
        require(!g.status().call().hasUncommittedChanges()) { "Commit or stash your changes first" }
        // ISO-8859-1 maps bytes 1:1, so the diff survives splitting untouched
        val text = mbox.toString(Charsets.ISO_8859_1).replace("\r\n", "\n")
        val mails = text.split(Regex("(?m)^(?=From [0-9a-f]{40} )")).filter { it.isNotBlank() }
        var count = 0
        for (mail in mails) {
            val head = mail.substringBefore("\n\n").replace(Regex("\n[ \t]+"), " ")
            fun header(n: String) = Regex("(?m)^$n: (.*)$").find(head)?.groupValues?.get(1)?.trim()
            val from = header("From") ?: error("Not a mailbox patch (use apply instead)")
            val subject = decodeWords(utf8(header("Subject").orEmpty())).replace(Regex("^\\[PATCH[^\\]]*]\\s*"), "")
            val rest = mail.substringAfter("\n\n")
            val diffAt = Regex("(?m)^diff --git ").find(rest)?.range?.first ?: error("Patch has no diff: $subject")
            val body = utf8(rest.substring(0, diffAt).split(Regex("(?m)^---$"))[0]).trim()
            val diff = rest.substring(diffAt).substringBefore("\n-- \n") + "\n"

            val who = decodeWords(utf8(from))
            val name = who.substringBefore('<').trim().trim('"')
            val email = who.substringAfter('<', "").substringBefore('>').ifBlank { who }
            val date = header("Date")?.let { runCatching { SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss Z", Locale.US).parse(it) }.getOrNull() }
            val zone = header("Date")?.takeLast(5)?.let { TimeZone.getTimeZone("GMT$it") } ?: TimeZone.getDefault()
            val author = PersonIdent(name.ifBlank { email }, email, date ?: Date(), zone)

            val touched = applyTo(g, diff.toByteArray(Charsets.ISO_8859_1))
            touched.forEach { stage(g, it) }
            g.commit().setAuthor(author).setCommitter(PersonIdent(committer, Date()))
                .setMessage(if (body.isEmpty()) subject else "$subject\n\n$body\n").call()
            count++
        }
        require(count > 0) { "No patches found" }
        "Applied $count ${if (count == 1) "commit" else "commits"}"
    }

    private fun utf8(latin1: String) = latin1.toByteArray(Charsets.ISO_8859_1).toString(Charsets.UTF_8)

    private fun decodeWords(s: String): String = s
        .replace(Regex("\\?=\\s+=\\?"), "?==?")
        .replace(Regex("=\\?[Uu][Tt][Ff]-8\\?([QqBb])\\?(.*?)\\?=")) { m ->
            val data = m.groupValues[2]
            if (m.groupValues[1].equals("b", true)) String(Base64.getDecoder().decode(data), Charsets.UTF_8)
            else {
                val out = ByteArrayOutputStream()
                var i = 0
                while (i < data.length) {
                    when {
                        data[i] == '=' && i + 2 < data.length -> { out.write(data.substring(i + 1, i + 3).toInt(16)); i += 3 }
                        data[i] == '_' -> { out.write(32); i++ }
                        else -> { out.write(data[i].code); i++ }
                    }
                }
                out.toString("UTF-8")
            }
        }

    /** One commit as a mailbox patch that `git am` accepts. */
    fun formatPatch(e: RepoEntry, rev: String): ByteArray = git(e) { g ->
        val c = commitOf(g.repository, rev)
        require(c.parentCount <= 1) { "Merge commits can't be exported" }
        val a = c.authorIdent
        val date = SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss Z", Locale.US).apply { timeZone = a.timeZone }.format(a.getWhen())
        val body = c.fullMessage.substringAfter('\n', "").trim()
        val out = ByteArrayOutputStream()
        out.write(
            ("From ${c.name} Mon Sep 17 00:00:00 2001\nFrom: ${a.name} <${a.emailAddress}>\nDate: $date\n" +
                "Subject: [PATCH] ${c.fullMessage.substringBefore('\n')}\n\n" + (if (body.isEmpty()) "" else "$body\n") + "---\n\n").toByteArray()
        )
        RevWalk(g.repository).use { rw ->
            val full = rw.parseCommit(c.id)
            val parent = if (full.parentCount == 0) null else rw.parseCommit(full.getParent(0).id)
            DiffFormatter(out).use { df ->
                df.setRepository(g.repository)
                df.format(parent?.tree, full.tree)
            }
        }
        out.write("-- \nGitsync\n\n".toByteArray())
        out.toByteArray()
    }
}
