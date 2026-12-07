package app.gitsync

import app.gitsync.data.RepoEntry
import app.gitsync.git.Console
import app.gitsync.git.FileTypes
import app.gitsync.git.GitActions
import app.gitsync.git.GitOps
import app.gitsync.git.More
import app.gitsync.git.Parts
import app.gitsync.git.Ssh
import app.gitsync.git.SshIdentity
import app.gitsync.git.ident
import org.eclipse.jgit.api.Git
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GitTest {
    @get:Rule val tmp = TemporaryFolder()
    private val who = ident("Tester", "t@example.com")

    private fun repo(name: String): RepoEntry {
        val dir = tmp.newFolder(name)
        GitActions.init(dir, "")
        val e = RepoEntry(name, name, "", dir.path, "", "main", "")
        File(dir, "a.txt").writeText("one\ntwo\nthree\n")
        GitActions.commit(e, listOf("a.txt"), "first", false, who)
        return e
    }

    private fun git(e: RepoEntry, line: String) = Console.run(e, "", who, line)
    private fun file(e: RepoEntry, name: String) = File(e.path, name)

    @Test fun consoleStatusAndPatchPaths() {
        val e = repo("r")
        assertEquals("On branch main\n\nnothing to commit, working tree clean", git(e, "status"))
        file(e, "a.txt").writeText("one\n2\nthree\n")
        assertTrue(git(e, "status").contains("Changes not staged:\n  modified:  a.txt"))
        val folder = tmp.newFolder("downloads")
        File(folder, "fix.patch").writeText("diff --git a/a.txt b/a.txt\n--- a/a.txt\n+++ b/a.txt\n@@ -1,3 +1,3 @@\n one\n-2\n+deux\n three\n")
        val missing = runCatching { git(e, "apply ${folder.path}/nope.patch") }
        assertTrue(missing.exceptionOrNull()!!.message!!.contains("fix.patch"))
        git(e, "git apply ${folder.path}/*.patch")
        assertEquals("one\ndeux\nthree\n", file(e, "a.txt").readText())
    }

    @Test fun fileIconsByName() {
        val expected = mapOf(
            ".gitignore" to "git", "README.md" to "readme", "eslint.config.mjs" to "eslint",
            "next-env.d.ts" to "typescript-def", "next.config.ts" to "next", "package.json" to "nodejs",
            "package-lock.json" to "nodejs", "tailwind.config.ts" to "tailwindcss", "tsconfig.json" to "tsconfig",
            "src/Main.kt" to "kotlin", "page.tsx" to "react_ts", "util.ts" to "typescript", "whatever.zzz" to "file",
        )
        assertEquals(expected, expected.keys.associateWith { FileTypes.of(it) })
    }

    @Test fun partialCommitDiscardAndStash() {
        val e = repo("r")
        file(e, "a.txt").writeText("changed\n")
        file(e, "b.txt").writeText("new\n")
        GitActions.commit(e, listOf("b.txt"), "only b", false, who)
        assertEquals(listOf("a.txt"), GitOps.changes(e).map { it.path })
        GitActions.stash(e, "wip", who)
        assertTrue(GitOps.changes(e).isEmpty())
        GitActions.stashApply(e, 0, true)
        assertEquals("changed\n", file(e, "a.txt").readText())
        file(e, "c.txt").writeText("x")
        GitActions.discard(e, listOf("a.txt", "c.txt"))
        assertTrue(GitOps.changes(e).isEmpty())
    }

    @Test fun branchesConflictsAndHistory() {
        val e = repo("r")
        git(e, "checkout -b feature")
        file(e, "a.txt").writeText("feature\n")
        git(e, "commit -am \"on feature\"")
        git(e, "switch main")
        file(e, "a.txt").writeText("main\n")
        git(e, "commit -am 'on main'")
        assertTrue(git(e, "merge feature").startsWith("Merge conflicts"))
        assertTrue(GitActions.opState(e).merging)
        GitActions.takeSide(e, "a.txt", false)
        GitActions.commit(e, emptyList(), "", false, who)
        assertEquals("feature\n", file(e, "a.txt").readText())
        assertTrue(!GitActions.opState(e).active)
        git(e, "tag v1")
        assertEquals("v1", git(e, "tag"))
        git(e, "reset --hard HEAD~1")
        assertEquals("main\n", file(e, "a.txt").readText())
        git(e, "cherry-pick feature")
        assertTrue(GitOps.changes(e).any { it.kind == "conflict" })
        GitActions.abort(e)
        assertTrue(GitOps.changes(e).isEmpty())
        git(e, "revert HEAD")
        assertEquals("one\ntwo\nthree\n", file(e, "a.txt").readText())
    }

    @Test fun partsBlameSearchAndCompare() {
        val e = repo("parts")
        val base = (1..12).joinToString("") { "line $it\n" }
        file(e, "b.txt").writeText(base)
        GitActions.commit(e, listOf("b.txt"), "add b", false, who)
        // two separate edits: line 2 at the top, line 11 at the bottom
        file(e, "b.txt").writeText(base.replace("line 2\n", "line 2 changed\n").replace("line 11\n", "line 11 changed\n"))
        val hunks = Parts.hunks(e, "b.txt")
        assertEquals(2, hunks.size)
        assertTrue(hunks[0].lines.contains("+line 2 changed"))
        // commit only the first edit
        GitActions.commit(e, listOf("b.txt"), "top only", false, who, mapOf("b.txt" to setOf(0)))
        val committed = Git.open(File(e.path)).use { g ->
            String(g.repository.open(g.repository.resolve("HEAD:b.txt")).bytes)
        }
        assertTrue(committed.contains("line 2 changed"))
        assertTrue(committed.contains("line 11\n"))
        // the second edit is still waiting in the working tree
        assertTrue(file(e, "b.txt").readText().contains("line 11 changed"))
        assertEquals(1, Parts.hunks(e, "b.txt").size)

        val blame = Parts.blame(e, "b.txt")
        assertEquals(12, blame.size)
        assertTrue(blame[1].sha != blame[0].sha)

        assertEquals(listOf("top only", "add b"), GitOps.fileLog(e, "b.txt").map { it.message })
        assertEquals(listOf("add b"), GitOps.search(e, "add b").map { it.message })
        assertEquals(1, GitOps.search(e, "TESTER").count { it.message == "first" })

        val first = GitOps.log(e, 10).last().sha
        val cmp = GitOps.commitDetail(e, "main", first, "x to main")
        assertEquals("x to main", cmp.title)
        assertTrue(cmp.files.any { it.path == "b.txt" })
    }

    @Test fun remotesRenameReflogCleanAndRewrite() {
        val e = repo("more")
        for (n in 2..4) { file(e, "f$n.txt").writeText("x$n\n"); GitActions.commit(e, listOf("f$n.txt"), "c$n", false, who) }
        More.addRemote(e, "backup", "https://example.com/x.git")
        assertEquals(listOf("backup"), More.remotes(e).map { it.name })
        More.removeRemote(e, "backup")
        assertTrue(More.remotes(e).isEmpty())
        More.renameBranch(e, "main", "trunk")
        assertEquals("trunk", GitActions.currentBranch(e))
        assertTrue(More.reflog(e).isNotEmpty())
        file(e, "junk.txt").writeText("j")
        More.clean(e)
        assertTrue(!file(e, "junk.txt").exists())
        // squash c4 into c3, drop c2
        val log = GitOps.log(e, 10) // c4 c3 c2 first
        val c4 = log[0].sha; val c3 = log[1].sha; val c2 = log[2].sha
        More.rewrite(e, listOf(c4, c3, c2), listOf(app.gitsync.git.RewriteStep(c3, "pick"), app.gitsync.git.RewriteStep(c4, "squash")), who)
        val after = GitOps.log(e, 10).map { it.message.trim() }
        assertEquals(2, after.size) // first + the squashed pair
        assertTrue(!file(e, "f2.txt").exists())
        assertTrue(file(e, "f4.txt").exists())
    }

    @Test fun patchFromRealGitShowsAsChanges() {
        fun sh(dir: File, vararg a: String): ByteArray {
            val pr = ProcessBuilder(listOf("git", "-c", "user.name=T", "-c", "user.email=t@t") + a).directory(dir).redirectErrorStream(true).start()
            val out = pr.inputStream.readBytes(); pr.waitFor(); return out
        }
        val src = File(tmp.root, "srcrepo").apply { mkdirs() }
        sh(src, "init", "-q", "-b", "main")
        File(src, "a.txt").writeText("one\ntwo\nthree\n")
        File(src, "sub").mkdirs()
        File(src, "sub/b.txt").writeText("x\ny\n")
        sh(src, "add", "-A"); sh(src, "commit", "-qm", "first")
        val e = repo("patched")
        // same starting point in the app's repo
        file(e, "sub").mkdirs()
        file(e, "sub/b.txt").writeText("x\ny\n")
        GitActions.commit(e, listOf("sub/b.txt"), "add b", false, who)
        File(src, "a.txt").writeText("one\ntwo changed\nthree\n")
        File(src, "sub/b.txt").writeText("x\ny\nz\n")
        File(src, "new.txt").writeText("brand new\n")
        sh(src, "add", "-A")
        sh(src, "commit", "-qm", "second")
        val patch = sh(src, "format-patch", "-1", "--stdout")
        println(String(patch))
        val touched = GitActions.apply(e, patch)
        println("touched $touched")
        val ch = GitOps.changes(e).associate { it.path to it.kind }
        println("changes $ch")
        assertEquals("modified", ch["a.txt"])
        assertEquals("modified", ch["sub/b.txt"])
        assertTrue(ch.containsKey("new.txt"))
    }

    @Test fun formatPatchThenAm() {
        val src = repo("src")
        val dst = RepoEntry("dst", "dst", "", tmp.newFolder("dst").path, "", "main", "")
        Git.cloneRepository().setURI(File(src.path).toURI().toString()).setDirectory(File(dst.path)).call().close()
        file(src, "a.txt").writeText("one\nTWO ✓\nthree\n")
        file(src, "dir").mkdirs()
        file(src, "dir/new.txt").writeText("hello\n")
        GitActions.commit(src, listOf("a.txt", "dir/new.txt"), "Add things\n\nWith a body", false, ident("Ann Author", "ann@example.com"))
        val patch = GitActions.formatPatch(src, "HEAD")
        GitActions.am(dst, patch, who)
        assertEquals("one\nTWO ✓\nthree\n", file(dst, "a.txt").readText())
        assertEquals("hello\n", file(dst, "dir/new.txt").readText())
        val top = GitOps.log(dst, 1).first()
        assertEquals("Add things", top.message)
        assertEquals("Ann Author", top.author)
        assertTrue(GitOps.changes(dst).isEmpty())
        // a patch that no longer applies leaves the tree alone
        assertTrue(runCatching { GitActions.apply(dst, patch) }.isFailure)
        assertTrue(GitOps.changes(dst).isEmpty())
    }

    @Test fun sshUrlsAndKeys() {
        assertTrue(Ssh.isSshUrl("git@github.com:a/b.git"))
        assertTrue(Ssh.isSshUrl("ssh://git@host:2222/a/b.git"))
        assertTrue(!Ssh.isSshUrl("https://github.com/a/b.git"))
        val (private, public) = Ssh.generate("test")
        assertTrue(public.startsWith("ssh-rsa "))
        assertEquals(public, Ssh.publicKey(private, "", "test"))
    }

    /** Runs in CI against a local sshd: RSA key made by the app, and an imported Ed25519 key. */
    @Test fun cloneAndPushOverSsh() {
        val dir = System.getenv("SSH_TEST_DIR")
        assumeTrue(dir != null)
        Ssh.knownHosts = tmp.newFile("known_hosts")
        val user = System.getProperty("user.name")
        val (private, public) = Ssh.generate("test")
        File(dir, "authorized_keys").appendText(public + "\n")
        val keys = listOf(SshIdentity(private, ""), SshIdentity(File(dir, "user_ed25519").readText(), "secret"))
        keys.forEachIndexed { i, key ->
            val origin = tmp.newFolder("origin$i.git")
            Git.init().setBare(true).setDirectory(origin).call().use { it.repository.updateRef("HEAD").link("refs/heads/main") }
            val seed = repo("seed$i")
            val url = "ssh://$user@127.0.0.1:2222${origin.path}"
            Ssh.identity = { key }
            GitActions.setRemote(seed, url)
            GitOps.push(seed, "", false)
            val copy = tmp.newFolder("copy$i")
            GitOps.clone(url, copy, "", "", org.eclipse.jgit.lib.NullProgressMonitor.INSTANCE)
            assertTrue(File(copy, "a.txt").isFile)
        }
    }
}
