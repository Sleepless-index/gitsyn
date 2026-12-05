package app.gitsync.ui

import android.os.Environment
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File

/** First run: get storage access, then pick the folder clones go into. */
@Composable
fun SetupScreen(storage: StorageAccess, onDone: (String) -> Unit) {
    val p = pal()
    val ctx = LocalContext.current
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()
    val pick = rememberFolderPicker { if (it != null) folder = it else toast(BAD_FOLDER) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Txt("Set up Gitsync", 26, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))

        Step(1, "Storage access", storage.granted) {
            if (!storage.granted) ActionBtn("Grant access", Icons.Default.Lock, filled = true, modifier = Modifier.fillMaxWidth()) { storage.request() }
        }

        AnimatedVisibility(storage.granted, enter = fadeIn() + expandVertically()) {
            Step(2, "Repository folder", folder != null) {
                folder?.let { Txt(it, 12, color = p.muted, mono = true) }
                ActionBtn("Choose folder", Icons.Default.FolderOpen, modifier = Modifier.fillMaxWidth()) { pick() }
                ActionBtn("Create a Gitsync folder", Icons.Default.CreateNewFolder, modifier = Modifier.fillMaxWidth()) {
                    val f = File(Environment.getExternalStorageDirectory(), "Gitsync")
                    if (f.isDirectory || f.mkdirs()) folder = f.path else toast("Couldn't create ${f.path}")
                }
            }
        }

        AnimatedVisibility(storage.granted && folder != null, enter = fadeIn() + expandVertically()) {
            ActionBtn("Continue", filled = true, modifier = Modifier.fillMaxWidth()) { folder?.let(onDone) }
        }
    }
}

@Composable
private fun Step(number: Int, title: String, done: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val p = pal()
    GCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (done) Icon(Icons.Default.CheckCircle, null, Modifier.size(20.dp), tint = p.ok)
                else Txt("$number", 15, FontWeight.Bold, p.accent, modifier = Modifier.width(20.dp))
                Txt(title, 15, FontWeight.SemiBold)
            }
            content()
        }
    }
}
