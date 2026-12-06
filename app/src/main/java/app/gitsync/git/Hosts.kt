package app.gitsync.git

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

data class Account(val host: String, val user: String, val token: String)

data class HostRepo(val fullName: String, val url: String, val description: String, val private: Boolean)

data class Issue(val number: Int, val title: String, val author: String, val open: Boolean, val url: String, val time: Long)

/** GitHub, GitLab and Gitea/Forgejo web APIs, reached with a personal access token. Blocking. */
object Hosts {
    private enum class Kind { GITHUB, GITLAB, GITEA }

    private fun kind(host: String) = when {
        host.contains("github") -> Kind.GITHUB
        host.contains("gitlab") -> Kind.GITLAB
        else -> Kind.GITEA
    }

    /** host and project path of a remote URL, or null when it isn't one. */
    fun split(url: String): Pair<String, String>? {
        val u = url.trim().removeSuffix("/").removeSuffix(".git")
        val m = Regex("^(?:[a-z+]+://)?(?:[^@/]+@)?([^/:]+)[:/](?:\\d+/)?(.+)$").find(u) ?: return null
        return m.groupValues[1].lowercase() to m.groupValues[2]
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun call(host: String, path: String, token: String, method: String = "GET", body: JSONObject? = null): String {
        val k = kind(host)
        val base = when (k) {
            Kind.GITHUB -> if (host == "github.com") "https://api.github.com" else "https://$host/api/v3"
            Kind.GITLAB -> "https://$host/api/v4"
            Kind.GITEA -> "https://$host/api/v1"
        }
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/json")
            if (token.isNotBlank()) when (k) {
                Kind.GITHUB -> c.setRequestProperty("Authorization", "Bearer $token")
                Kind.GITLAB -> c.setRequestProperty("PRIVATE-TOKEN", token)
                Kind.GITEA -> c.setRequestProperty("Authorization", "token $token")
            }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error(
                if (code == 401 || code == 403) "The host refused the token ($code)" else "Request failed ($code)",
            )
            return text
        } finally {
            c.disconnect()
        }
    }

    private fun time(s: String) = runCatching { Instant.parse(s).toEpochMilli() }.getOrDefault(0L)

    fun repos(a: Account): List<HostRepo> {
        val k = kind(a.host)
        val path = when (k) {
            Kind.GITHUB -> "/user/repos?per_page=100&sort=updated"
            Kind.GITLAB -> "/projects?membership=true&per_page=100&order_by=last_activity_at"
            Kind.GITEA -> "/user/repos?limit=50"
        }
        val arr = JSONArray(call(a.host, path, a.token))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
            when (k) {
                Kind.GITLAB -> HostRepo(o.getString("path_with_namespace"), o.getString("http_url_to_repo"), o.optString("description", ""), o.optString("visibility") != "public")
                else -> HostRepo(o.getString("full_name"), o.getString("clone_url"), o.optString("description", ""), o.optBoolean("private"))
            }
        }
    }

    /** Issues, or pull / merge requests, of the project behind [remoteUrl]. */
    fun issues(remoteUrl: String, token: String, pulls: Boolean, open: Boolean): List<Issue> {
        val (host, path) = split(remoteUrl) ?: error("Not a hosted remote")
        val k = kind(host)
        val state = if (open) "open" else "closed"
        val req = when (k) {
            Kind.GITHUB -> if (pulls) "/repos/$path/pulls?state=$state&per_page=50" else "/repos/$path/issues?state=$state&per_page=50"
            Kind.GITLAB -> "/projects/${enc(path)}/${if (pulls) "merge_requests" else "issues"}?state=${if (open) "opened" else "closed"}&per_page=50"
            Kind.GITEA -> "/repos/$path/issues?type=${if (pulls) "pulls" else "issues"}&state=$state&limit=50"
        }
        val arr = JSONArray(call(host, req, token))
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            // GitHub lists pull requests among issues
            .filter { k != Kind.GITHUB || pulls || !it.has("pull_request") }
            .map { o ->
                Issue(
                    if (k == Kind.GITLAB) o.getInt("iid") else o.getInt("number"),
                    o.getString("title"),
                    (o.optJSONObject("user") ?: o.optJSONObject("author"))?.let { it.optString("login").ifBlank { it.optString("username") } }.orEmpty(),
                    open,
                    if (k == Kind.GITLAB) o.getString("web_url") else o.getString("html_url"),
                    time(o.optString("created_at")),
                )
            }
    }

    /** Creates an issue and returns its web address. */
    fun createIssue(remoteUrl: String, token: String, title: String, text: String): String {
        val (host, path) = split(remoteUrl) ?: error("Not a hosted remote")
        val k = kind(host)
        val body = JSONObject().put("title", title).put(if (k == Kind.GITLAB) "description" else "body", text)
        val req = if (k == Kind.GITLAB) "/projects/${enc(path)}/issues" else "/repos/$path/issues"
        val o = JSONObject(call(host, req, token, "POST", body))
        return if (k == Kind.GITLAB) o.getString("web_url") else o.getString("html_url")
    }
}
