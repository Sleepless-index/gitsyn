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
)

data class RepoStatus(
    val state: RepoState = RepoState.OK,
    val ahead: Int = 0,
    val behind: Int = 0,
    val changes: Int = 0,
    val conflicts: List<String> = emptyList(),
    val message: String? = null,
)

/** kind: added | modified | deleted | untracked | conflict */
data class ChangeItem(val path: String, val kind: String)

data class CommitItem(
    val sha: String,
    val shortSha: String,
    val message: String,
    val author: String,
    val time: Long,
)

data class FileItem(val name: String, val isDir: Boolean, val modified: Long)

data class FileDiff(val path: String, val added: Int, val removed: Int, val lines: List<String>)

data class CommitDetail(val commit: CommitItem, val files: List<FileDiff>)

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
)
