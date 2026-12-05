package app.gitsync.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

const val BAD_FOLDER = "Pick a folder on internal storage or an SD card"

fun folderName(n: String) = n.trim().replace('/', '_').replace("..", "_").ifBlank { "repo" }

class StorageAccess(val granted: Boolean, val request: () -> Unit)

@Composable
fun rememberStorageAccess(): StorageAccess {
    val ctx = LocalContext.current
    fun check() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(check()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = check() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = check() }
    return StorageAccess(granted) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            )
        } else legacy.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
}

/** System folder picker. Reports a real filesystem path (JGit needs one), or null if there is none. */
@Composable
fun rememberFolderPicker(onPicked: (String?) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onPicked(treePath(uri))
    }
    return { launcher.launch(null) }
}

@Suppress("DEPRECATION")
private fun treePath(uri: Uri): String? {
    val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    fun public(dir: String) = Environment.getExternalStoragePublicDirectory(dir).path
    return when (uri.authority) {
        "com.android.externalstorage.documents" -> {
            val volume = id.substringBefore(':')
            val rest = id.substringAfter(':', "")
            val root = when (volume) {
                "primary" -> Environment.getExternalStorageDirectory().path
                "home" -> public(Environment.DIRECTORY_DOCUMENTS)
                else -> "/storage/$volume"
            }
            if (rest.isEmpty()) root else "$root/$rest"
        }
        "com.android.providers.downloads.documents" -> when {
            id.startsWith("raw:") -> id.removePrefix("raw:")
            id == "downloads" -> public(Environment.DIRECTORY_DOWNLOADS)
            else -> null
        }
        else -> null
    }
}
