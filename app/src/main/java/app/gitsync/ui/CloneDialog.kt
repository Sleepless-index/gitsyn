package app.gitsync.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.gitsync.data.CloneProgress
import app.gitsync.data.CloneUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class Phase { CONFIRM, RUNNING, DONE, FAILED }

@Composable
fun CloneDialog(vm: AppViewModel, c: CloneUi, defaultBase: String) {
    val p = pal()
    val ctx = LocalContext.current
    var base by remember(c.url) { mutableStateOf(defaultBase) }
    var nested by remember(c.url) { mutableStateOf(true) }
    val pick = rememberFolderPicker {
        if (it != null) base = it else Toast.makeText(ctx, BAD_FOLDER, Toast.LENGTH_LONG).show()
    }
    val phase = when {
        c.doneId != null -> Phase.DONE
        c.error != null -> Phase.FAILED
        c.progress != null -> Phase.RUNNING
        else -> Phase.CONFIRM
    }
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }

    Dialog(
        // back hides a running clone, it never silently kills it
        onDismissRequest = { if (c.running) vm.hideClone() else vm.dismissClone() },
        properties = DialogProperties(dismissOnClickOutside = false),
    ) {
        AnimatedVisibility(appear, enter = scaleIn(tween(220), initialScale = 0.88f) + fadeIn(tween(220))) {
            Surface(color = p.bgSurface, contentColor = p.text, shape = RoundedCornerShape(22.dp)) {
                AnimatedContent(
                    targetState = phase,
                    transitionSpec = { (fadeIn(tween(200)) togetherWith fadeOut(tween(120))) using SizeTransform() },
                    label = "clone",
                ) { ph ->
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (ph) {
                            Phase.CONFIRM -> {
                                val nestedPath = File(base, c.name).path
                                val free by produceState<Pair<Boolean, Boolean>?>(null, nestedPath, base) {
                                    value = withContext(Dispatchers.IO) {
                                        // list() is null when the folder doesn't exist yet
                                        File(nestedPath).let { !it.isFile && it.list().isNullOrEmpty() } to File(base).list().isNullOrEmpty()
                                    }
                                }
                                val nestedFree = free?.first ?: true
                                val directFree = free?.second ?: false
                                val useNested = nested || !directFree
                                Txt("Clone ${c.name}", 18, FontWeight.Bold)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Txt(base, 12, color = p.muted, mono = true, modifier = Modifier.weight(1f))
                                    IconBtn(Icons.Default.FolderOpen, p.accent) { pick() }
                                }
                                Choice("Nested", nestedPath, useNested, true, if (nestedFree) null else "Already exists") { nested = true }
                                Choice("Direct", base, !useNested, directFree, if (free == null || directFree) null else "Folder is not empty") { nested = false }
                                Buttons(
                                    "Cancel", { vm.dismissClone() },
                                    "Clone", free != null && (!useNested || nestedFree),
                                ) { vm.startClone(if (useNested) nestedPath else base) }
                            }

                            Phase.RUNNING -> {
                                Txt("Cloning ${c.name}", 18, FontWeight.Bold, maxLines = 1)
                                c.progress?.let { Progress(it, c.cancelling) }
                                Buttons(
                                    "Cancel", { vm.cancelClone() },
                                    "Hide", true, firstEnabled = !c.cancelling,
                                ) { vm.hideClone() }
                            }

                            Phase.DONE -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Default.CheckCircle, null, Modifier.size(24.dp), tint = p.ok)
                                    Txt("Cloned ${c.name}", 18, FontWeight.Bold)
                                }
                                Txt(c.progress?.path.orEmpty(), 12, color = p.muted, mono = true)
                                Buttons("Close", { vm.dismissClone() }, "Open", true) {
                                    c.doneId?.let { vm.openRepo(it) }
                                    vm.dismissClone()
                                }
                            }

                            Phase.FAILED -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Default.Error, null, Modifier.size(24.dp), tint = p.danger)
                                    Txt("Clone failed", 18, FontWeight.Bold)
                                }
                                Txt(c.error.orEmpty(), 13, color = p.muted)
                                Buttons("Close", { vm.dismissClone() }, "Retry", true) { vm.prepareClone(c.url, c.name, c.user, c.token) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(title: String, path: String, selected: Boolean, enabled: Boolean, note: String?, onClick: () -> Unit) {
    val p = pal()
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f).clip(shape)
            .background(if (selected) p.accent.copy(alpha = 0.14f) else p.bgRaised)
            .border(1.dp, if (selected) p.accent else p.border, shape)
            .clickable(enabled = enabled, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            if (selected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked, null,
            Modifier.size(18.dp), tint = if (selected) p.accent else p.muted,
        )
        Column(Modifier.weight(1f)) {
            Txt(title, 14, FontWeight.SemiBold)
            Txt(path, 11, color = p.muted, mono = true)
            if (note != null) Txt(note, 11, color = p.warn)
        }
    }
}

@Composable
private fun Progress(c: CloneProgress, cancelling: Boolean) {
    val p = pal()
    Txt(c.path, 11, color = p.muted, mono = true)
    c.finished.takeLast(4).forEach { Txt("✓ $it", 11, color = p.muted, mono = true, maxLines = 1) }
    val fraction = if (c.total > 0) (c.done.toFloat() / c.total).coerceIn(0f, 1f) else null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(if (cancelling) "Cancelling…" else c.stage, 13, FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
        Txt(
            when {
                fraction != null -> "${c.done}/${c.total} · ${(fraction * 100).toInt()}%"
                c.done > 0 -> "${c.done}"
                else -> ""
            },
            12, color = p.muted, mono = true,
        )
    }
    val smooth by animateFloatAsState(fraction ?: 0f, tween(150), label = "progress")
    val bar = Modifier.fillMaxWidth()
    if (fraction != null) LinearProgressIndicator(progress = { smooth }, modifier = bar, color = p.accent, trackColor = p.bgRaised)
    else LinearProgressIndicator(modifier = bar, color = p.accent, trackColor = p.bgRaised)
}

@Composable
private fun Buttons(
    first: String, onFirst: () -> Unit,
    second: String, secondEnabled: Boolean, firstEnabled: Boolean = true,
    onSecond: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionBtn(first, enabled = firstEnabled, modifier = Modifier.weight(1f), onClick = onFirst)
        ActionBtn(second, filled = true, enabled = secondEnabled, modifier = Modifier.weight(1f), onClick = onSecond)
    }
}
