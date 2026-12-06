package app.gitsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Unified diff lines, with the code itself highlighted like in the file viewer. */
@Composable
fun DiffLines(lines: List<String>, path: String = "") {
    val p = pal()
    val rows = remember(lines, path, p.dark) {
        val isCode = { l: String -> l.isNotEmpty() && !l.startsWith("@@") }
        // the +/- marker is cut off so it doesn't confuse the highlighter, and put back in front
        val code = lines.map { if (isCode(it)) it.drop(1) else "" }
        val styled = highlightLines(code, langOf(path), SyntaxColors(p.dark))
        lines.mapIndexed { i, l ->
            val marker = when {
                l.startsWith("+") -> p.ok
                l.startsWith("-") -> p.danger
                else -> null
            }
            l to buildAnnotatedString {
                if (!isCode(l)) append(l.ifEmpty { " " })
                else { append(l.take(1)); if (marker != null) addStyle(SpanStyle(color = marker), 0, 1); append(styled[i]) }
            }
        }
    }
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(IntrinsicSize.Max)) {
            rows.forEach { (l, text) ->
                val bg = when {
                    l.startsWith("+") -> p.ok.copy(alpha = 0.18f)
                    l.startsWith("-") -> p.danger.copy(alpha = 0.18f)
                    l.startsWith("@@") -> p.accent.copy(alpha = 0.15f)
                    else -> Color.Transparent
                }
                Text(
                    text, Modifier.fillMaxWidth().background(bg).padding(horizontal = 8.dp, vertical = 1.dp),
                    color = if (l.startsWith("@@")) p.accent else p.text,
                    fontSize = 11.sp, fontFamily = FontFamily.Monospace, softWrap = false,
                )
            }
        }
    }
}
