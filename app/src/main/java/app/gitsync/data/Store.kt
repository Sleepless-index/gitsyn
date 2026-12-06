package app.gitsync.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import app.gitsync.git.Ssh
import app.gitsync.git.SshIdentity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private val LOCK = Any()

/** Repos, prefs and the activity log live in plain prefs; tokens live in encrypted prefs. */
class Store(ctx: Context) {
    init {
        Ssh.knownHosts = File(ctx.filesDir, "known_hosts")
        Ssh.identity = { sshKey() }
    }

    private val sp = ctx.getSharedPreferences("gitsync", Context.MODE_PRIVATE)
    private val secure: SharedPreferences by lazy {
        val key = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            ctx, "gitsync_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    // ---- repos ----
    fun repos(): List<RepoEntry> = synchronized(LOCK) {
        val arr = JSONArray(sp.getString("repos", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RepoEntry(
                id = o.getString("id"), name = o.getString("name"), owner = o.optString("owner"),
                path = o.getString("path"), remoteUrl = o.optString("remoteUrl"),
                branch = o.optString("branch", "main"), username = o.optString("username"),
                autoSync = o.optBoolean("autoSync"), lastSynced = o.optLong("lastSynced"),
                authorName = o.optString("authorName"), authorEmail = o.optString("authorEmail"),
            )
        }
    }

    fun saveRepos(list: List<RepoEntry>) = synchronized(LOCK) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("name", it.name); put("owner", it.owner)
                put("path", it.path); put("remoteUrl", it.remoteUrl); put("branch", it.branch)
                put("username", it.username); put("autoSync", it.autoSync); put("lastSynced", it.lastSynced)
                put("authorName", it.authorName); put("authorEmail", it.authorEmail)
            })
        }
        sp.edit().putString("repos", arr.toString()).apply()
    }

    fun updateRepo(id: String, f: (RepoEntry) -> RepoEntry) = synchronized(LOCK) {
        saveRepos(repos().map { if (it.id == id) f(it) else it })
    }

    // ---- secrets ----
    // ---- hosting accounts ----
    fun accounts(): List<app.gitsync.git.Account> = runCatching {
        val arr = org.json.JSONArray(secure.getString("accounts", "[]"))
        (0 until arr.length()).map { arr.getJSONObject(it) }.map { app.gitsync.git.Account(it.getString("host"), it.optString("user"), it.getString("token")) }
    }.getOrDefault(emptyList())

    fun saveAccounts(list: List<app.gitsync.git.Account>) {
        val arr = org.json.JSONArray()
        list.forEach { arr.put(org.json.JSONObject().put("host", it.host).put("user", it.user).put("token", it.token)) }
        secure.edit().putString("accounts", arr.toString()).apply()
    }

    /** The project's own token, or the one of a signed-in account for the same host. */
    fun tokenFor(e: RepoEntry): String = token(e.id).ifBlank {
        val host = app.gitsync.git.Hosts.split(e.remoteUrl)?.first
        accounts().firstOrNull { it.host == host }?.token.orEmpty()
    }

    fun token(id: String): String = secure.getString("t_$id", "") ?: ""
    fun setToken(id: String, token: String) = secure.edit().putString("t_$id", token).apply()
    fun dropToken(id: String) = secure.edit().remove("t_$id").apply()

    // ---- SSH key (encrypted) ----
    fun sshKey(): SshIdentity? = secure.getString("ssh_private", null)?.let { SshIdentity(it, secure.getString("ssh_pass", "") ?: "") }
    fun sshPublicKey(): String = secure.getString("ssh_public", "") ?: ""
    fun setSshKey(private: String, public: String, passphrase: String) =
        secure.edit().putString("ssh_private", private).putString("ssh_public", public).putString("ssh_pass", passphrase).apply()
    fun dropSshKey() = secure.edit().remove("ssh_private").remove("ssh_public").remove("ssh_pass").apply()

    // ---- prefs ----
    fun prefs(): Prefs = Prefs(
        theme = sp.getString("theme", "dark") ?: "dark",
        autoSync = sp.getBoolean("autoSync", false),
        intervalMin = sp.getInt("intervalMin", 30),
        wifiOnly = sp.getBoolean("wifiOnly", true),
        authorName = sp.getString("authorName", "") ?: "",
        authorEmail = sp.getString("authorEmail", "") ?: "",
        repoBase = sp.getString("repoBase", "") ?: "",
    )

    fun savePrefs(p: Prefs) {
        sp.edit().putString("theme", p.theme).putBoolean("autoSync", p.autoSync)
            .putInt("intervalMin", p.intervalMin).putBoolean("wifiOnly", p.wifiOnly)
            .putString("authorName", p.authorName).putString("authorEmail", p.authorEmail)
            .putString("repoBase", p.repoBase).apply()
    }

    // ---- activity log ----
    fun log(): List<LogEntry> = synchronized(LOCK) {
        val arr = JSONArray(sp.getString("log", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            LogEntry(o.getLong("t"), o.getString("r"), o.getString("a"), o.getBoolean("ok"), o.getString("m"))
        }
    }

    fun addLog(e: LogEntry) = synchronized(LOCK) {
        val next = (listOf(e) + log()).take(200)
        val arr = JSONArray()
        next.forEach {
            arr.put(JSONObject().apply {
                put("t", it.time); put("r", it.repo); put("a", it.action); put("ok", it.ok); put("m", it.message)
            })
        }
        sp.edit().putString("log", arr.toString()).apply()
    }

    fun clearLog() = synchronized(LOCK) { sp.edit().putString("log", "[]").apply() }
}
