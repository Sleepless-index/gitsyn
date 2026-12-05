package app.gitsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val QUICK = listOf("status", "log -n 10", "diff", "branch -a", "stash list", "help", "clear")

@Composable
fun ConsoleTab(vm: AppViewModel, d: DetailState, busy: Boolean) {
    val p = pal()
    var line by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(d.console.size) { if (d.console.isNotEmpty()) list.animateScrollToItem(d.console.lastIndex) }

    fun run(cmd: String) {
        if (cmd.isBlank() || busy) return
        vm.runConsole(cmd)
        line = ""
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (d.console.isEmpty()) item { Txt("Type help to list commands", 12, color = p.muted, mono = true) }
            items(d.console) { entry ->
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Txt("$ ${entry.command}", 12, FontWeight.Bold, p.accent, mono = true)
                        Box(Modifier.horizontalScroll(rememberScrollState())) {
                            Txt(entry.output, 11, color = if (entry.ok) p.text else p.danger, mono = true, softWrap = false)
                        }
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QUICK.forEach { q -> Pill(q, false) { run(q) } }
        }
        HorizontalDivider(color = p.border)
        Row(Modifier.fillMaxWidth().background(p.bgSurface).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("git", 13, FontWeight.Bold, p.muted, mono = true)
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                line, { line = it }, Modifier.weight(1f).padding(vertical = 14.dp), singleLine = true,
                textStyle = TextStyle(color = p.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { run(line) }),
            )
            IconBtn(Icons.Default.PlayArrow, p.accent) { run(line) }
        }
    }
}
