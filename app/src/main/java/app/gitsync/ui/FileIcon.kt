package app.gitsync.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.gitsync.R
import app.gitsync.git.FileTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

@Composable
fun FileIcon(name: String, size: Int = 18) {
    val type = FileTypes.of(name)
    val res = (if (pal().dark) null else lightIcon(type)) ?: icon(type)
    Image(painterResource(res), null, Modifier.size(size.dp))
}

// the card lists every row at once, so decode a few images at a time
private val thumbGate = Semaphore(3)
private const val MAX_THUMB_FILE = 40L * 1024 * 1024
private val thumbCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

private fun loadThumb(file: File, px: Int): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = max(info.size.width, info.size.height)
            if (side > px) {
                val s = px.toFloat() / side
                dec.setTargetSize(max(1, (info.size.width * s).toInt()), max(1, (info.size.height * s).toInt()))
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val side = max(bounds.outWidth, bounds.outHeight)
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = max(1, side / px) })
    }
}.getOrNull()

/** Decodes image bytes (first frame for animated ones), scaled down so the longest side is at most [maxSide]. */
fun decodeImage(bytes: ByteArray, maxSide: Int = 2048): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = max(info.size.width, info.size.height)
            if (side > maxSide) {
                val k = maxSide.toFloat() / side
                dec.setTargetSize(max(1, (info.size.width * k).toInt()), max(1, (info.size.height * k).toInt()))
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val side = max(bounds.outWidth, bounds.outHeight)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = max(1, side / maxSide) })
    }
}.getOrNull()

/** True when [name] should get a picture preview instead of a type icon. */
fun hasThumb(name: String) = FileTypes.of(name) == "image"

/** Square preview of an image file; shows the type icon while it loads or if it can't be decoded. */
@Composable
fun FileThumb(file: File, name: String, size: Int = 44) {
    val p = pal()
    val px = with(LocalDensity.current) { size.dp.roundToPx() } * 2
    val bmp by produceState<Bitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            if (!file.isFile || file.length() > MAX_THUMB_FILE) return@withContext null
            val key = "${file.path}:${file.lastModified()}:${file.length()}"
            thumbCache.get(key) ?: thumbGate.withPermit { loadThumb(file, px) }?.also { thumbCache.put(key, it) }
        }
    }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(p.bgRaised), Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else FileIcon(name)
    }
}

private fun icon(type: String): Int = when (type) {
    "document" -> R.drawable.ft_document
    "typescript" -> R.drawable.ft_typescript
    "typescript-def" -> R.drawable.ft_typescript_def
    "javascript" -> R.drawable.ft_javascript
    "react" -> R.drawable.ft_react
    "react_ts" -> R.drawable.ft_react_ts
    "json" -> R.drawable.ft_json
    "html" -> R.drawable.ft_html
    "css" -> R.drawable.ft_css
    "sass" -> R.drawable.ft_sass
    "markdown" -> R.drawable.ft_markdown
    "readme" -> R.drawable.ft_readme
    "license" -> R.drawable.ft_license
    "changelog" -> R.drawable.ft_changelog
    "contributing" -> R.drawable.ft_contributing
    "yaml" -> R.drawable.ft_yaml
    "toml" -> R.drawable.ft_toml
    "xml" -> R.drawable.ft_xml
    "svg" -> R.drawable.ft_svg
    "kotlin" -> R.drawable.ft_kotlin
    "java" -> R.drawable.ft_java
    "gradle" -> R.drawable.ft_gradle
    "android" -> R.drawable.ft_android
    "jar" -> R.drawable.ft_jar
    "python" -> R.drawable.ft_python
    "rust" -> R.drawable.ft_rust
    "go" -> R.drawable.ft_go
    "c" -> R.drawable.ft_c
    "cpp" -> R.drawable.ft_cpp
    "h" -> R.drawable.ft_h
    "csharp" -> R.drawable.ft_csharp
    "swift" -> R.drawable.ft_swift
    "dart" -> R.drawable.ft_dart
    "php" -> R.drawable.ft_php
    "ruby" -> R.drawable.ft_ruby
    "lua" -> R.drawable.ft_lua
    "vue" -> R.drawable.ft_vue
    "svelte" -> R.drawable.ft_svelte
    "console" -> R.drawable.ft_console
    "powershell" -> R.drawable.ft_powershell
    "nodejs" -> R.drawable.ft_nodejs
    "npm" -> R.drawable.ft_npm
    "yarn" -> R.drawable.ft_yarn
    "pnpm" -> R.drawable.ft_pnpm
    "tsconfig" -> R.drawable.ft_tsconfig
    "next" -> R.drawable.ft_next
    "vite" -> R.drawable.ft_vite
    "webpack" -> R.drawable.ft_webpack
    "babel" -> R.drawable.ft_babel
    "eslint" -> R.drawable.ft_eslint
    "prettier" -> R.drawable.ft_prettier
    "postcss" -> R.drawable.ft_postcss
    "tailwindcss" -> R.drawable.ft_tailwindcss
    "jest" -> R.drawable.ft_jest
    "vitest" -> R.drawable.ft_vitest
    "editorconfig" -> R.drawable.ft_editorconfig
    "git" -> R.drawable.ft_git
    "diff" -> R.drawable.ft_diff
    "docker" -> R.drawable.ft_docker
    "makefile" -> R.drawable.ft_makefile
    "settings" -> R.drawable.ft_settings
    "tune" -> R.drawable.ft_tune
    "lock" -> R.drawable.ft_lock
    "key" -> R.drawable.ft_key
    "certificate" -> R.drawable.ft_certificate
    "database" -> R.drawable.ft_database
    "table" -> R.drawable.ft_table
    "log" -> R.drawable.ft_log
    "image" -> R.drawable.ft_image
    "audio" -> R.drawable.ft_audio
    "video" -> R.drawable.ft_video
    "font" -> R.drawable.ft_font
    "pdf" -> R.drawable.ft_pdf
    "zip" -> R.drawable.ft_zip
    "exe" -> R.drawable.ft_exe
    "word" -> R.drawable.ft_word
    "powerpoint" -> R.drawable.ft_powerpoint
    "graphql" -> R.drawable.ft_graphql
    "proto" -> R.drawable.ft_proto
    "terraform" -> R.drawable.ft_terraform
    "jupyter" -> R.drawable.ft_jupyter
    "scala" -> R.drawable.ft_scala
    "r" -> R.drawable.ft_r
    "perl" -> R.drawable.ft_perl
    "haskell" -> R.drawable.ft_haskell
    "elixir" -> R.drawable.ft_elixir
    "assembly" -> R.drawable.ft_assembly
    "objective-c" -> R.drawable.ft_objective_c
    "zig" -> R.drawable.ft_zig
    "solidity" -> R.drawable.ft_solidity
    "nginx" -> R.drawable.ft_nginx
    "robots" -> R.drawable.ft_robots
    "todo" -> R.drawable.ft_todo
    else -> R.drawable.ft_file
}

private fun lightIcon(type: String): Int? = when (type) {
    "toml" -> R.drawable.ft_toml_light
    "pnpm" -> R.drawable.ft_pnpm_light
    "next" -> R.drawable.ft_next_light
    else -> null
}
