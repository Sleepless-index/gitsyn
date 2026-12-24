package app.gitsync.data

enum class RepoState { OK, AHEAD, BEHIND, DIVERGED, DIRTY, CONFLICT, AUTH, ERROR }

data class RepoEntry(
    val id: String,
    val name: String,
    val owner: String,
    val path: String,
    val remoteUrl: String,
    val branch: String,
    val username: String,
    val autoSync: Boolean = false,
    val lastSynced: Long = 0L,
    /** Overrides the author from Settings for this project when set. */
    val authorName: String = "",
    val authorEmail: String = "",
) {
    fun nameFor(p: Prefs) = authorName.ifBlank { p.authorName }
    fun emailFor(p: Prefs) = authorEmail.ifBlank { p.authorEmail }
}

data class RepoStatus(
    val state: RepoState = RepoState.OK,
    val ahead: Int = 0,
    val behind: Int = 0,
    val changes: Int = 0,
    val conflicts: List<String> = emptyList(),
    val message: String? = null,
    val lastCommit: Long = 0L,
    val sizeBytes: Long = -1L, // whole repo folder including .git; -1 until measured
)

data class BranchItem(val name: String, val local: Boolean, val time: Long)

/** kind: added | modified | deleted | untracked | conflict */
data class ChangeItem(val path: String, val kind: String)

data class CommitItem(
    val sha: String,
    val shortSha: String,
    val message: String,
    val author: String,
    val time: Long,
    val email: String = "",
)

data class FileItem(val name: String, val isDir: Boolean)

/** The clone popup: confirm (no progress yet) → running → done or failed. */
data class CloneUi(
    val url: String,
    val name: String,
    val user: String,
    val token: String,
    val progress: CloneProgress? = null,
    val error: String? = null,
    val doneId: String? = null,
    val hidden: Boolean = false,
    val cancelling: Boolean = false,
) {
    val running get() = progress != null && error == null && doneId == null
}

data class CloneProgress(
    val name: String,
    val path: String,
    val stage: String = "Connecting",
    val done: Int = 0,
    val total: Int = 0,
    val finished: List<String> = emptyList(),
)

/** [blob] is the git object of a binary file's content (the removed version if [deleted]), so images can be shown. */
data class FileDiff(
    val path: String, val added: Int, val removed: Int, val lines: List<String>,
    val blob: String? = null, val deleted: Boolean = false,
)

data class CommitDetail(val commit: CommitItem, val files: List<FileDiff>, val title: String? = null)

/** One separate change inside a file, so parts of a file can be committed. */
data class RemoteItem(val name: String, val url: String)

data class ReflogItem(val sha: String, val message: String, val time: Long)

data class Hunk(val index: Int, val header: String, val lines: List<String>)

data class BlameLine(val number: Int, val sha: String, val author: String, val time: Long, val text: String)

data class RepoMeta(
    val commits: Int,
    val branches: Int,
    val tags: Int,
    val sizeBytes: Long,
)

data class LogEntry(
    val time: Long,
    val repo: String,
    val action: String,
    val ok: Boolean,
    val message: String,
)

data class Prefs(
    val theme: String = "dark", // dark | light | system
    val autoSync: Boolean = false,
    val intervalMin: Int = 30,
    val wifiOnly: Boolean = true,
    val authorName: String = "",
    val authorEmail: String = "",
    val repoBase: String = "", // folder new clones go into, picked on first run
)
