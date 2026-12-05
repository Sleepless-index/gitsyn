package app.gitsync.ui

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import java.io.File

/** Placeholder origin that relative links and images in a README resolve against. */
internal const val HOST = "repo.invalid"

private val extensions = listOf(
    TablesExtension.create(), StrikethroughExtension.create(),
    TaskListItemsExtension.create(), AutolinkExtension.create(),
)
private val parser = Parser.builder().extensions(extensions).build()
private val renderer = HtmlRenderer.builder().extensions(extensions).build()

private fun css(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

private fun page(markdown: String, p: Pal) = """
<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
body{margin:0;padding:14px;color:${css(p.text)};background:${css(p.bgSurface)};font:14px/1.55 sans-serif;overflow-wrap:break-word}
body>:first-child{margin-top:0}body>:last-child{margin-bottom:0}
a{color:${css(p.accent)};text-decoration:none}
img,video{max-width:100%;height:auto}
h1,h2{border-bottom:1px solid ${css(p.border)};padding-bottom:4px}
h1{font-size:22px}h2{font-size:18px}h3{font-size:16px}
code{font-family:monospace;font-size:12px;background:${css(p.bgRaised)};border-radius:4px;padding:1px 4px}
pre{background:${css(p.bgRaised)};border-radius:6px;padding:10px;overflow-x:auto}
pre code{padding:0;background:none}
table{border-collapse:collapse;display:block;overflow-x:auto}
th,td{border:1px solid ${css(p.border)};padding:5px 9px}
blockquote{margin-left:0;padding-left:12px;border-left:3px solid ${css(p.borderStrong)};color:${css(p.muted)}}
hr{border:0;border-top:1px solid ${css(p.border)}}
ul,ol{padding-left:22px}
</style></head><body>${renderer.render(parser.parse(markdown))}</body></html>
"""

/**
 * Renders Markdown including embedded HTML (`<p align="center">`, `<img>`, `<details>` …).
 * JavaScript stays disabled because READMEs are untrusted.
 */
@Composable
fun ReadmeView(markdown: String, repoPath: String, sub: String) {
    val p = pal()
    val html = remember(markdown, p) { page(markdown, p) }
    val base = remember(sub) {
        val dir = sub.split('/').filter { it.isNotEmpty() }.joinToString("") { Uri.encode(it) + "/" }
        "https://$HOST/$dir"
    }
    key(html, repoPath, base) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setBackgroundColor(p.bgSurface.toArgb())
                    isVerticalScrollBarEnabled = false
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val url = request.url
                            if (url.host != HOST && url.scheme in listOf("http", "https", "mailto")) {
                                runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                            }
                            return true
                        }

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                            if (request.url.host == HOST) localFile(repoPath, request.url) else null
                    }
                    loadDataWithBaseURL(base, html, "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() },
        )
    }
}

/** Serves an image from the working tree, never anything outside it. */
internal fun localFile(repoPath: String, url: Uri): WebResourceResponse {
    val empty = WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
    return runCatching {
        val root = File(repoPath).canonicalFile
        val f = File(root, url.path.orEmpty()).canonicalFile
        if (!f.path.startsWith(root.path + File.separator) || !f.isFile) return empty
        val ext = f.extension.lowercase()
        val mime = if (ext == "svg") "image/svg+xml"
        else MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        WebResourceResponse(mime, null, f.inputStream())
    }.getOrDefault(empty)
}
