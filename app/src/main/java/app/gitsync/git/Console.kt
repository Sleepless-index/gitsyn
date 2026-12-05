package app.gitsync.git

import app.gitsync.data.RepoEntry
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.BranchTrackingStatus
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** A git command line on top of JGit (Android ships no git binary). Blocking. */
object Console {
    const val HELP = """status, log [-n N], diff [--staged] [path], show <rev>
add <path>, commit -m <msg> [-a] [--amend]
push [-f] [--tags], pull [--rebase], fetch
branch [name] [-d|-D name], checkout|switch [-b|-c] <name>
merge <rev>, rebase <rev>, --abort, --continue
reset [--soft|--mixed|--hard] [rev], restore <path>
revert <rev>, cherry-pick <rev>
stash [list|pop|apply|drop], tag [name] [-d name]
remote [-v], remote set-url origin <url>
apply <file.patch>, am <file.patch>
Phone folders work as paths: ~/storage/downloads/fix.patch"""

    fun split(line: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var has = false
        for (ch in line) {
            when {
                quote != null -> if (ch == quote) quote = null else cur.append(ch)
                ch == '"' || ch == '\'' -> { quote = ch; has = true }
                ch.isWhitespace() -> if (has) { out += cur.toString(); cur.clear(); has = false }
                else -> { cur.append(ch); has = true }
            }
        }
        require(quote == null) { "Unclosed quote" }
        if (has) out += cur.toString()
        return out
    }

    /** Maps the Termux and shell spellings of phone folders onto shared storage; other paths are relative to the repo. */
    fun resolvePath(path: String, repo: File, storage: File): File {
        val folders = listOf(
            "~/storage/downloads" to "Download", "~/storage/shared" to "", "~/storage/dcim" to "DCIM",
            "~/storage/pictures" to "Pictures", "~/storage/music" to "Music", "~/storage/movies" to "Movies",
            "~/downloads" to "Download", "~/Download" to "Download", "~/Downloads" to "Download", "~" to "",
        )
        for ((prefix, folder) in folders) {
            if (path == prefix || path.startsWith("$prefix/")) {
                val base = if (folder.isEmpty()) storage else File(storage, folder)
                val rest = path.removePrefix(prefix).trimStart('/')
                return if (rest.isEmpty()) base else File(base, rest)
            }
        }
        return File(path).let { if (it.isAbsolute) it else File(repo, path) }
    }

    /** Finds a patch by path; `*` in the file name is allowed when it matches exactly one file. */
    private fun findPatch(path: String, repo: File, storage: File): File {
        val f = resolvePath(path, repo, storage)
        if (f.isFile) return f
        val siblings = f.parentFile?.listFiles().orEmpty().filter { it.isFile }
        if ('*' in f.name) {
            val glob = Regex(f.name.split('*').joinToString(".*") { Regex.escape(it) })
            val hits = siblings.filter { glob.matches(it.name) }
            if (hits.size == 1) return hits[0]
            if (hits.size > 1) error("Several files match, pick one:\n" + hits.map { it.name }.sorted().joinToString("\n"))
        }
        val patches = siblings.map { it.name }.filter { it.endsWith(".patch") || it.endsWith(".diff") }.sorted()
        error("No such file: ${f.path}" + if (patches.isEmpty()) "" else "\nPatch files in that folder:\n" + patches.joinToString("\n"))
    }

    private fun status(g: Git): String {
        val s = g.status().call()
        val branch = g.repository.branch
        return buildString {
            appendLine("On branch $branch")
            BranchTrackingStatus.of(g.repository, branch)?.let { t ->
                val up = Repository.shortenRefName(t.remoteTrackingBranch)
                fun commits(n: Int) = "$n commit${if (n == 1) "" else "s"}"
                appendLine(
                    when {
                        t.aheadCount > 0 && t.behindCount > 0 -> "Your branch and '$up' have diverged (${t.aheadCount} ahead, ${t.behindCount} behind)."
                        t.aheadCount > 0 -> "Your branch is ahead of '$up' by ${commits(t.aheadCount)}."
                        t.behindCount > 0 -> "Your branch is behind '$up' by ${commits(t.behindCount)}."
                        else -> "Your branch is up to date with '$up'."
                    }
                )
            }
            fun group(title: String, files: List<Pair<String, String>>) {
                if (files.isEmpty()) return
                appendLine()
                appendLine("$title:")
                files.sortedBy { it.second }.forEach { (kind, path) -> appendLine("  $kind$path") }
            }
            group("Unmerged paths", s.conflicting.map { "both modified:  " to it })
            group(
                "Changes to be committed",
                s.added.map { "new file:  " to it } + s.changed.map { "modified:  " to it } + s.removed.map { "deleted:   " to it },
            )
            group("Changes not staged", s.modified.map { "modified:  " to it } + s.missing.map { "deleted:   " to it })
            group("Untracked files", s.untracked.map { "" to it })
            if (s.isClean) { appendLine(); appendLine("nothing to commit, working tree clean") }
        }.trimEnd()
    }

    fun run(
        e: RepoEntry, token: String, who: PersonIdent, line: String,
        storage: File = File("/storage/emulated/0"),
    ): String {
        var args = split(line)
        if (args.firstOrNull() == "git") args = args.drop(1)
        val cmd = args.firstOrNull() ?: return HELP
        val rest = args.drop(1)
        val flags = rest.filter { it.startsWith("-") }
        val words = rest.filterNot { it.startsWith("-") }
        fun has(vararg f: String) = f.any { it in flags }
        fun word(what: String) = words.firstOrNull() ?: error("Missing $what")
        fun only(vararg allowed: String) = flags.firstOrNull { it !in allowed }?.let { error("Unsupported option: $it") }
        fun open() = Git.open(File(e.path))
        fun patchFile(): ByteArray = findPatch(word("patch file"), File(e.path), storage).readBytes()

        return when (cmd) {
            "help" -> HELP
            "status" -> open().use { status(it) }
            "log" -> open().use { g ->
                val n = rest.indexOf("-n").takeIf { it >= 0 }?.let { rest.getOrNull(it + 1)?.toIntOrNull() } ?: 20
                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                g.log().setMaxCount(n).call().joinToString("\n") { "${it.name.take(8)} ${fmt.format(it.authorIdent.getWhen())} ${it.shortMessage}" }
            }
            "diff" -> open().use { g ->
                only("--staged", "--cached")
                val out = ByteArrayOutputStream()
                val d = g.diff().setOutputStream(out).setCached(has("--staged", "--cached"))
                words.firstOrNull()?.let { d.setPathFilter(org.eclipse.jgit.treewalk.filter.PathFilter.create(it)) }
                d.call()
                out.toString("UTF-8").ifBlank { "No differences" }
            }
            "show" -> GitActions.formatPatch(e, words.firstOrNull() ?: "HEAD").toString(Charsets.UTF_8)
            "add" -> open().use { g ->
                val p = word("path")
                g.add().addFilepattern(p).call()
                g.add().addFilepattern(p).setUpdate(true).call()
                "Staged $p"
            }
            "commit" -> open().use { g ->
                val at = rest.indexOfFirst { it == "-m" || it == "-am" }
                val msg = if (at >= 0) rest.getOrNull(at + 1) ?: error("Missing message") else null
                only("-m", "-a", "-am", "--amend")
                if (has("-a", "-am")) g.add().addFilepattern(".").setUpdate(true).call()
                val amend = has("--amend")
                val c = g.commit().setCommitter(who).setAmend(amend)
                if (!amend) c.setAuthor(who).setAllowEmpty(false)
                c.setMessage(msg ?: if (amend) g.log().setMaxCount(1).call().first().fullMessage else error("Use: commit -m <message>"))
                c.call().let { "[${g.repository.branch} ${it.name.take(8)}] ${it.shortMessage}" }
            }
            "push" -> {
                only("-f", "--force", "--tags")
                if (has("--tags")) GitActions.pushTags(e, token)
                else { GitOps.push(e, token, has("-f", "--force")); "Pushed" }
            }
            "pull" -> { only("--rebase"); if (has("--rebase")) GitActions.pullRebase(e, token, who) else GitOps.pull(e, token) }
            "fetch" -> { GitOps.fetch(e, token); "Fetched" }
            "branch" -> {
                only("-d", "-D", "-a")
                when {
                    has("-d", "-D") -> GitActions.deleteBranch(e, word("branch"), has("-D"))
                    words.isNotEmpty() -> open().use { it.branchCreate().setName(words[0]).call(); "Created ${words[0]}" }
                    else -> open().use { g ->
                        val list = g.branchList()
                        if (has("-a")) list.setListMode(org.eclipse.jgit.api.ListBranchCommand.ListMode.ALL)
                        list.call().joinToString("\n") {
                            val n = Repository.shortenRefName(it.name)
                            if (n == g.repository.branch) "* $n" else "  $n"
                        }
                    }
                }
            }
            "checkout", "switch" -> {
                only("-b", "-c", "--")
                if (has("--")) GitActions.discard(e, words)
                else if (has("-b", "-c")) GitActions.createBranch(e, word("branch"), words.getOrNull(1) ?: "HEAD")
                else { GitOps.checkout(e, word("branch")); "Switched to ${words[0]}" }
            }
            "restore" -> { only(); GitActions.discard(e, words.ifEmpty { error("Missing path") }) }
            "merge" -> { only("--abort"); if (has("--abort")) GitActions.abort(e) else GitActions.merge(e, word("revision"), who) }
            "rebase" -> {
                only("--abort", "--continue")
                when {
                    has("--abort") -> GitActions.abort(e)
                    has("--continue") -> GitActions.continueRebase(e)
                    else -> GitActions.rebase(e, word("revision"), who)
                }
            }
            "reset" -> {
                only("--soft", "--mixed", "--hard")
                GitActions.reset(e, words.firstOrNull() ?: "HEAD", flags.firstOrNull()?.removePrefix("--") ?: "mixed")
            }
            "revert" -> GitActions.revert(e, word("revision"), who)
            "cherry-pick" -> GitActions.cherryPick(e, word("revision"), who)
            "stash" -> {
                val n = words.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
                when (words.firstOrNull()) {
                    null, "push" -> GitActions.stash(e, rest.indexOf("-m").takeIf { it >= 0 }?.let { rest.getOrNull(it + 1) }.orEmpty(), who)
                    "list" -> GitActions.stashes(e).joinToString("\n") { "stash@{${it.index}}: ${it.message}" }.ifEmpty { "No stashes" }
                    "pop" -> GitActions.stashApply(e, n, true)
                    "apply" -> GitActions.stashApply(e, n, false)
                    "drop" -> GitActions.stashDrop(e, n)
                    else -> error("Unknown stash command")
                }
            }
            "tag" -> {
                only("-d")
                when {
                    has("-d") -> GitActions.deleteTag(e, word("tag"))
                    words.isNotEmpty() -> GitActions.createTag(e, words[0], words.getOrNull(1) ?: "HEAD")
                    else -> GitActions.tags(e).joinToString("\n").ifEmpty { "No tags" }
                }
            }
            "remote" -> when (words.firstOrNull()) {
                null -> "origin ${GitActions.remoteUrl(e)}"
                "add", "set-url" -> {
                    require(words.getOrNull(1) == "origin" && words.size == 3) { "Only origin is supported" }
                    GitActions.setRemote(e, words[2]); "origin set"
                }
                else -> error("Unknown remote command")
            }
            "apply" -> { only(); "Applied to ${GitActions.apply(e, patchFile()).joinToString()}" }
            "am" -> { only(); GitActions.am(e, patchFile(), who) }
            else -> error("Unknown command: $cmd. Type help.")
        }
    }
}
