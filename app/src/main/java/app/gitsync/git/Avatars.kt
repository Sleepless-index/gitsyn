package app.gitsync.git

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Git commits only carry a name and email, so the picture is looked up from the hosting service
 * (GitHub, GitLab, Gitea), falling back to Gravatar. Blocking; call from Dispatchers.IO only.
 */
object Avatars {
    private val found = ConcurrentHashMap<String, Bitmap>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val locks = ConcurrentHashMap<String, Any>()

    // one lookup per email at a time, but different people load in parallel; a miss is retried after two minutes
    fun load(remoteUrl: String, token: String, sha: String, email: String): Bitmap? {
        val mail = email.trim().lowercase()
        if (mail.isEmpty()) return null
        found[mail]?.let { return it }
        failedAt[mail]?.let { if (System.currentTimeMillis() - it < 120_000) return null }
        synchronized(locks.computeIfAbsent(mail) { Any() }) {
            found[mail]?.let { return it }
            val bmp = sequenceOf(
                { githubNoReply(mail) },
                { fromHost(remoteUrl, token, sha, mail) },
                { "https://www.gravatar.com/avatar/${md5(mail)}?s=128&d=404" },
            ).firstNotNullOfOrNull { source -> runCatching { source()?.let { image(it) } }.getOrNull() }
            if (bmp != null) { found[mail] = bmp; failedAt.remove(mail) } else failedAt[mail] = System.currentTimeMillis()
            return bmp
        }
    }

    /** 12345+name@users.noreply.github.com */
    private fun githubNoReply(mail: String): String? {
        if (!mail.endsWith("@users.noreply.github.com")) return null
        val local = mail.substringBefore('@')
        val id = local.substringBefore('+', "")
        return if (id.isNotEmpty() && id.all { it.isDigit() }) "https://avatars.githubusercontent.com/u/$id?s=128"
        else "https://github.com/${local.substringAfter('+')}.png?size=128"
    }

    private fun fromHost(remoteUrl: String, token: String, sha: String, mail: String): String? {
        var url = remoteUrl.trim()
        // SSH remotes point at the same host; look it up over https without the token
        val ssh = Ssh.isSshUrl(url)
        if (ssh) url = "https://" + url.removePrefix("ssh://").substringAfter('@').replaceFirst(Regex(":(\\d+/)?"), "/")
        val token = if (ssh) "" else token
        val uri = URI(url)
        if (uri.scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        val authority = if (uri.port > 0) "$host:${uri.port}" else host
        val repo = uri.path.orEmpty().trim('/').removeSuffix(".git")
        return when {
            host == "github.com" ->
                commitAuthor("https://api.github.com/repos/$repo/commits/$sha", if (token.isBlank()) null else "Bearer $token")
            "gitlab" in host -> {
                val url = "https://$authority/api/v4/avatar?size=128&email=${URLEncoder.encode(mail, "UTF-8")}"
                json(url, if (token.isBlank()) null else "Bearer $token")?.optString("avatar_url")?.ifBlank { null }
                    ?.let { if (it.startsWith("/")) "https://$authority$it" else it }
            }
            else ->
                commitAuthor("https://$authority/api/v1/repos/$repo/git/commits/$sha", if (token.isBlank()) null else "token $token")
        }
    }

    private fun commitAuthor(url: String, auth: String?): String? =
        json(url, auth)?.optJSONObject("author")?.optString("avatar_url")?.ifBlank { null }

    /** Authenticated API call. Redirects are not followed so the token never leaves the host. */
    private fun json(url: String, auth: String?): JSONObject? {
        val c = connect(url)
        c.instanceFollowRedirects = false
        if (auth != null) c.setRequestProperty("Authorization", auth)
        return try {
            if (c.responseCode == 200) JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            // a stale or under-scoped token shouldn't hide public avatars
            else if (auth != null && c.responseCode in 401..403) json(url, null)
            else null
        } finally {
            c.disconnect()
        }
    }

    private fun image(url: String): Bitmap? {
        val c = connect(url)
        return try {
            if (c.responseCode == 200) c.inputStream.use { BitmapFactory.decodeStream(it) } else null
        } finally {
            c.disconnect()
        }
    }

    private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 6000
        readTimeout = 6000
        setRequestProperty("User-Agent", "Gitsync")
    }

    private fun md5(s: String) =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
