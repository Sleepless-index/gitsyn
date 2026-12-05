package app.gitsync.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SshCard(vm: AppViewModel, ui: UiState) {
    val p = pal()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var importing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    GCard(Modifier.fillMaxWidth().animateContentSize()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt("SSH key", 15, FontWeight.SemiBold)
            if (ui.sshBusy) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent, trackColor = p.bgRaised)
            } else if (ui.sshPublicKey.isBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionBtn("Generate", Icons.Default.Key, filled = true) { vm.generateSshKey() }
                    ActionBtn("Import", Icons.Default.FileUpload) { importing = true }
                }
            } else {
                Txt("Add this public key to your Git host", 11, color = p.muted)
                Txt(ui.sshPublicKey, 11, color = p.muted, mono = true, maxLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionBtn("Copy", Icons.Default.ContentCopy, filled = true) {
                        clipboard.setText(AnnotatedString(ui.sshPublicKey))
                        Toast.makeText(ctx, "Public key copied", Toast.LENGTH_SHORT).show()
                    }
                    ActionBtn("Remove", color = p.danger) { removing = true }
                }
            }
            ActionBtn("Forget saved hosts") { vm.forgetHosts() }
            Txt("Use only if a server's host key really changed", 11, color = p.muted)
        }
    }

    if (removing) ConfirmDialog("Remove SSH key?", "SSH remotes stop working until you add another.", "Remove", { vm.deleteSshKey() }) { removing = false }

    if (importing) {
        var key by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) key = runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes().also { b -> require(b.size < 100_000) }) }
            }.getOrNull().orEmpty()
        }
        AlertDialog(
            onDismissRequest = { importing = false },
            containerColor = p.bgSurface,
            title = { Text("Import private key") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth().height(140.dp), label = { Text("Private key") })
                    ActionBtn("From file", Icons.Default.FolderOpen) { file.launch(arrayOf("*/*")) }
                    Field(pass, { pass = it }, "Passphrase (if any)", password = true)
                }
            },
            confirmButton = { TextButton({ vm.importSshKey(key, pass); importing = false }, enabled = key.isNotBlank()) { Text("Import") } },
            dismissButton = { TextButton({ importing = false }) { Text("Cancel") } },
        )
    }
}
