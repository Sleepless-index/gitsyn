package app.gitsync.git

import app.gitsync.data.BlameLine
import app.gitsync.data.Hunk
import app.gitsync.data.RepoEntry
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.diff.Edit
import org.eclipse.jgit.diff.HistogramDiff
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RawTextComparator
import org.eclipse.jgit.dircache.DirCacheEditor
import org.eclipse.jgit.dircache.DirCacheEntry
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.FileMode
import java.io.File

/** Committing only some of the changes inside a file, and blame. */
object Parts {
    private fun lines(b: ByteArray): List<String> {
        val t = RawText(b)
        return (0 until t.size()).map { t.getString(it, it + 1, false) }
    }

    private class Split(val old: List<String>, val new: List<String>, val edits: List<Edit>)

    private fun split(g: Git, path: String): Split? {
        val id = g.repository.resolve("HEAD:$path") ?: return null
        val oldBytes = g.repository.open(id).bytes
        val f = File(g.repository.workTree, path)
        if (!f.isFile) return null
        val newBytes = f.readBytes()
        if (RawText.isBinary(oldBytes) || RawText.isBinary(newBytes)) return null
        val edits = HistogramDiff().diff(RawTextComparator.DEFAULT, RawText(oldBytes), RawText(newBytes))
        return Split(lines(oldBytes), lines(newBytes), edits)
    }

    private fun clean(s: String) = s.trimEnd('\n', '\r')

    /** The separate changes of a tracked text file. Empty when it can't be split. */
    fun hunks(e: RepoEntry, path: String): List<Hunk> = Git.open(File(e.path)).use { g ->
        val s = split(g, path) ?: return@use emptyList()
        s.edits.mapIndexed { i, ed ->
            Hunk(
                i,
                "@@ -${ed.beginA + 1},${ed.endA - ed.beginA} +${ed.beginB + 1},${ed.endB - ed.beginB} @@",
                s.old.subList(ed.beginA, ed.endA).map { "-" + clean(it) } + s.new.subList(ed.beginB, ed.endB).map { "+" + clean(it) },
            )
        }
    }

    /** The file as it would be with only the [chosen] changes applied to the last commit. */
    internal fun content(old: List<String>, new: List<String>, edits: List<Edit>, chosen: Set<Int>): String {
        val out = StringBuilder()
        var pos = 0
        edits.forEachIndexed { i, ed ->
            for (k in pos until ed.beginA) out.append(old[k])
            val src = if (i in chosen) new.subList(ed.beginB, ed.endB) else old.subList(ed.beginA, ed.endA)
            src.forEach { out.append(it) }
            pos = ed.endA
        }
        for (k in pos until old.size) out.append(old[k])
        return out.toString()
    }

    /** Puts the chosen changes of [path] into the index, leaving the file itself alone. */
    fun stage(g: Git, path: String, chosen: Set<Int>) {
        val s = split(g, path) ?: error("Can't split $path")
        val bytes = content(s.old, s.new, s.edits, chosen).toByteArray(Charsets.UTF_8)
        val repo = g.repository
        val id = repo.newObjectInserter().use { ins -> ins.insert(Constants.OBJ_BLOB, bytes).also { ins.flush() } }
        val dc = repo.lockDirCache()
        try {
            val ed = dc.editor()
            ed.add(object : DirCacheEditor.PathEdit(path) {
                override fun apply(ent: DirCacheEntry) {
                    if (ent.rawMode == 0) ent.setFileMode(FileMode.REGULAR_FILE)
                    ent.setObjectId(id)
                    ent.setLength(bytes.size)
                }
            })
            ed.commit()
        } finally {
            dc.unlock()
        }
    }

    fun blame(e: RepoEntry, path: String): List<BlameLine> = Git.open(File(e.path)).use { g ->
        val r = g.blame().setFilePath(path).setFollowFileRenames(true).call() ?: error("No history for this file yet")
        val text = r.resultContents
        (0 until minOf(text.size(), 5000)).map { i ->
            // lines not committed yet have no source commit
            val c = r.getSourceCommit(i)
            if (c == null) BlameLine(i + 1, "", "Uncommitted", System.currentTimeMillis(), text.getString(i))
            else BlameLine(i + 1, c.name, r.getSourceAuthor(i)?.name ?: "", c.commitTime * 1000L, text.getString(i))
        }
    }
}
