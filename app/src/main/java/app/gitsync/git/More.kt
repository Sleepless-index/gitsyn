package app.gitsync.git

import app.gitsync.data.ReflogItem
import app.gitsync.data.RemoteItem
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.RebaseCommand
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.lib.RepositoryState
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.lib.RebaseTodoLine
import org.eclipse.jgit.transport.URIish
import app.gitsync.data.RepoEntry
import java.io.File

/** One commit in a history rewrite: [action] is pick, reword, squash or fixup. */
data class RewriteStep(val sha: String, val action: String, val message: String = "")

/** Remotes, branch rename, reflog, clean and history rewriting. */
object More {
    private fun <T> git(e: RepoEntry, block: (Git) -> T): T = Git.open(File(e.path)).use(block)

    fun remotes(e: RepoEntry): List<RemoteItem> = git(e) { g ->
        g.remoteList().call().map { RemoteItem(it.name, it.urIs.firstOrNull()?.toString().orEmpty()) }
    }

    fun addRemote(e: RepoEntry, name: String, url: String): String = git(e) { g ->
        require(name.isNotBlank() && Repository.isValidRefName("refs/remotes/$name/x")) { "Invalid remote name" }
        require(url.isNotBlank()) { "Enter a URL" }
        require(g.remoteList().call().none { it.name == name }) { "$name already exists" }
        g.remoteAdd().setName(name).setUri(URIish(url.trim())).call()
        "Added $name"
    }

    fun removeRemote(e: RepoEntry, name: String): String = git(e) { it.remoteRemove().setRemoteName(name).call(); "Removed $name" }

    fun renameBranch(e: RepoEntry, old: String, new: String): String = git(e) { g ->
        require(Repository.isValidRefName("refs/heads/$new")) { "Invalid branch name" }
        g.branchRename().setOldName(old).setNewName(new).call()
        "Renamed $old to $new"
    }

    fun reflog(e: RepoEntry, max: Int = 100): List<ReflogItem> = git(e) { g ->
        g.reflog().call().take(max).map { ReflogItem(it.newId.name, it.comment.orEmpty(), it.who.`when`.time) }
    }

    fun clean(e: RepoEntry): String = git(e) { g ->
        val gone = g.clean().setCleanDirectories(true).call()
        "Removed ${gone.size} ${if (gone.size == 1) "file" else "files"}"
    }

    /**
     * Rewrites the commits in [steps] (oldest first). Commits left out are dropped.
     * Everything after the oldest commit listed in [window] is replayed on top of its parent.
     */
    fun rewrite(e: RepoEntry, window: List<String>, steps: List<RewriteStep>, who: PersonIdent): String = git(e) { g ->
        require(g.repository.repositoryState == RepositoryState.SAFE) { "Finish the current operation first" }
        require(steps.isEmpty() || steps.first().action !in listOf("squash", "fixup")) { "The oldest commit can't be squashed" }
        val oldest = window.last()
        val base = RevWalk(g.repository).use { rw ->
            rw.parseCommit(g.repository.resolve(oldest)).parents.firstOrNull() ?: error("Can't rewrite the first commit")
        }
        if (g.repository.config.getString("user", null, "name") == null) {
            g.repository.config.setString("user", null, "name", who.name)
            g.repository.config.setString("user", null, "email", who.emailAddress)
            g.repository.config.save()
        }
        val queue = ArrayDeque(steps.filter { it.action == "reword" || it.action == "squash" })
        val handler = object : RebaseCommand.InteractiveHandler {
            override fun prepareSteps(todo: MutableList<RebaseTodoLine>) {
                val old = todo.toList()
                todo.clear()
                for (s in steps) {
                    val line = old.first { s.sha.startsWith(it.commit.name()) }
                    val action = when (s.action) {
                        "reword" -> RebaseTodoLine.Action.REWORD
                        "squash" -> RebaseTodoLine.Action.SQUASH
                        "fixup" -> RebaseTodoLine.Action.FIXUP
                        else -> RebaseTodoLine.Action.PICK
                    }
                    todo.add(RebaseTodoLine(action, line.commit, line.shortMessage))
                }
            }

            override fun modifyCommitMessage(commit: String): String {
                val s = queue.removeFirstOrNull() ?: return commit
                return if (s.action == "reword" && s.message.isNotBlank()) s.message else commit
            }
        }
        val r = g.rebase().setUpstream(base).runInteractively(handler).call()
        when (r.status) {
            org.eclipse.jgit.api.RebaseResult.Status.OK, org.eclipse.jgit.api.RebaseResult.Status.FAST_FORWARD,
            org.eclipse.jgit.api.RebaseResult.Status.UP_TO_DATE -> "History rewritten"
            org.eclipse.jgit.api.RebaseResult.Status.STOPPED, org.eclipse.jgit.api.RebaseResult.Status.CONFLICTS ->
                "Conflicts — resolve in Changes, then continue"
            else -> error("Rewrite failed: ${r.status}")
        }
    }
}
