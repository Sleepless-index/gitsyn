package app.gitsync.git

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

enum class FileKind { TEXT, IMAGE, BINARY, TOO_LARGE }

/** A file opened from the working tree. [text] always uses \n; line endings and BOM are restored on save. */
data class FileDoc(
    val path: String,
    val kind: FileKind,
    val size: Long,
    val text: String = "",
    val editable: Boolean = false,
    val crlf: Boolean = false,
    val bom: Boolean = false,
    val stamp: Int = 0, // hash of the bytes on disk when read
)

private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "svg", "avif")

fun isImage(name: String) = name.substringAfterLast('.', "").lowercase() in IMAGE_EXT

/** Blocking. Call from Dispatchers.IO only. */
object RepoFiles {
    private const val MAX_VIEW = 1_000_000L
    private const val MAX_EDIT = 600_000L

    /** Resolves [rel] inside the repo, refusing symlinks or paths that lead outside it. */
    private fun resolve(root: String, rel: String): File {
        val base = File(root).canonicalFile
        val f = File(base, rel).canonicalFile
        require(f.path.startsWith(base.path + File.separator)) { "File points outside the repository" }
        return f
    }

    fun load(root: String, rel: String): FileDoc {
        val f = resolve(root, rel)
        require(f.isFile) { "Not a file" }
        val size = f.length()
        val image = isImage(f.name)
        val svg = f.extension.equals("svg", ignoreCase = true)
        if (image && !svg) return FileDoc(rel, FileKind.IMAGE, size, stamp = f.lastModified().hashCode())
        if (size > MAX_VIEW) return FileDoc(rel, if (image) FileKind.IMAGE else FileKind.TOO_LARGE, size)
        return decode(rel, f.readBytes())
    }

    private fun decode(rel: String, bytes: ByteArray): FileDoc {
        val size = bytes.size.toLong()
        val decoded = if (bytes.any { it == 0.toByte() }) null else runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
        val image = isImage(rel)
        if (decoded == null) return FileDoc(rel, if (image) FileKind.IMAGE else FileKind.BINARY, size)

        val bom = decoded.startsWith('﻿')
        var text = if (bom) decoded.substring(1) else decoded
        // only normalise files that are CRLF throughout, so mixed endings survive untouched
        val lf = text.count { it == '\n' }
        val crlf = lf > 0 && text.indices.count { text[it] == '\n' && it > 0 && text[it - 1] == '\r' } == lf
        if (crlf) text = text.replace("\r\n", "\n")
        return FileDoc(
            rel, if (image) FileKind.IMAGE else FileKind.TEXT, size, text,
            editable = size <= MAX_EDIT, crlf = crlf, bom = bom, stamp = bytes.contentHashCode(),
        )
    }

    /** Writes [text] back. Returns null, writing nothing, if the file changed since [doc] was read. */
    fun save(root: String, doc: FileDoc, text: String, overwrite: Boolean): FileDoc? {
        val f = resolve(root, doc.path)
        if (!overwrite && (!f.isFile || f.readBytes().contentHashCode() != doc.stamp)) return null
        var out = if (doc.crlf) text.replace("\n", "\r\n") else text
        if (doc.bom) out = "﻿$out"
        val bytes = out.toByteArray(Charsets.UTF_8)
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
        return decode(doc.path, bytes)
    }
}
