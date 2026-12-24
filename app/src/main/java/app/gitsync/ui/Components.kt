package app.gitsync.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import app.gitsync.data.RepoState
import kotlinx.coroutines.launch

@Composable
fun Txt(
    text: String,
    size: Int = 14,
    weight: FontWeight = FontWeight.Normal,
    color: Color = pal().text,
    mono: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Unspecified,
) {
    Text(
        text, modifier, textAlign = align, color = color, fontSize = size.sp, fontWeight = weight,
        fontFamily = if (mono) FontFamily.Monospace else null,
        // ellipsis without wrapping would cut multi-line text down to its first line
        maxLines = maxLines, overflow = if (softWrap) TextOverflow.Ellipsis else TextOverflow.Clip, softWrap = softWrap,
    )
}

@Composable
fun GCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = pal()
    val shape = RoundedCornerShape(12.dp)
    val m = modifier.clip(shape).background(p.bgSurface).border(1.dp, p.border, shape)
    Column(if (onClick != null) m.clickable(onClick = onClick) else m, content = content)
}

@Composable
fun BranchChip(text: String) {
    val p = pal()
    val shape = RoundedCornerShape(6.dp)
    Box(Modifier.clip(shape).background(p.bgRaised).border(1.dp, p.border, shape).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Txt(text, 11, color = p.text, mono = true, maxLines = 1)
    }
}

@Composable
fun Dot(color: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

@Composable
fun IconBtn(icon: ImageVector, tint: Color = pal().muted, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
    }
}

@Composable
fun ActionBtn(
    text: String,
    icon: ImageVector? = null,
    filled: Boolean = false,
    color: Color = pal().accent,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = pal()
    val shape = RoundedCornerShape(9.dp)
    val fg = if (filled) Color.White else p.text
    Row(
        modifier.height(36.dp).clip(shape)
            .background(if (filled) color else Color.Transparent)
            .border(1.dp, if (filled) color else p.borderStrong, shape)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = fg)
        Txt(text, 13, FontWeight.SemiBold, fg, maxLines = 1)
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val p = pal()
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.clip(shape)
            .background(if (selected) p.accent else p.bgRaised)
            .border(1.dp, if (selected) p.accent else p.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) { Txt(text, 13, FontWeight.Medium, if (selected) Color.White else p.text) }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    password: Boolean = false,
    mono: Boolean = false,
) {
    val p = pal()
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier,
        label = { Text(label) }, singleLine = true,
        textStyle = TextStyle(fontSize = 14.sp, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Text),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.accent, unfocusedBorderColor = p.border,
            focusedTextColor = p.text, unfocusedTextColor = p.text,
            focusedLabelColor = p.accent, unfocusedLabelColor = p.muted, cursorColor = p.accent,
        ),
    )
}

@Composable
fun SwitchRow(title: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    val p = pal()
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(title, 14, FontWeight.Medium)
            if (sub != null) Txt(sub, 11, color = p.muted)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.White))
    }
}

/** Set by SheetHost so a sheet can slide while its scrim fades. */
val LocalSheetScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/**
 * Switching between sibling tabs, timed like DropSauce's bottom bar: the old tab clears in 80ms,
 * then the new one arrives from the side it sits on, growing slightly. [density] converts dp to px.
 */
fun tabSwitch(forward: Boolean, density: Float): ContentTransform {
    val dir = if (forward) 1 else -1
    val inSpec = tween<Float>(185, delayMillis = 80, easing = EmphasizedDecelerate)
    val enter = fadeIn(tween(160, delayMillis = 80, easing = LinearOutSlowInEasing)) +
        slideInHorizontally(tween(185, delayMillis = 80, easing = EmphasizedDecelerate)) { (dir * 24 * density).toInt() } +
        scaleIn(inSpec, initialScale = 0.97f)
    val exit = fadeOut(tween(80, easing = FastOutLinearInEasing)) +
        slideOutHorizontally(tween(80, easing = EmphasizedAccelerate)) { (-dir * 18 * density).toInt() } +
        scaleOut(tween(80, easing = EmphasizedAccelerate), targetScale = 0.985f)
    return enter togetherWith exit
}

/** Opening a page (Material shared axis X, as DropSauce does for sub-screens). */
fun pageEnter(forward: Boolean, density: Float): EnterTransition =
    fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) +
        slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { ((if (forward) 30 else -30) * density).toInt() }

/** Leaving a page: the other half of [pageEnter]. */
fun pageExit(forward: Boolean, density: Float): ExitTransition =
    fadeOut(tween(90, easing = FastOutLinearInEasing)) +
        slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { ((if (forward) -30 else 30) * density).toInt() }

/**
 * Drawn inside the activity window on purpose. Material's ModalBottomSheet opens its own window whose
 * back callback outranks the keyboard, so a back swipe closed the whole sheet instead of the keyboard.
 * Only the grab handle drags the sheet away, so swipes inside it just scroll.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalAnimationApi::class)
@Composable
fun BottomSheet(
    onDismiss: () -> Unit,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    tall: Boolean = false,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = pal()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeOpen = WindowInsets.isImeVisible
    val back = {
        if (imeOpen) {
            keyboard?.hide(); focus.clearFocus()
        } else onDismiss()
    }
    BackHandler(onBack = back)
    val slide = LocalSheetScope.current?.run {
        Modifier.animateEnterExit(enter = slideInVertically(tween(260)) { it }, exit = slideOutVertically(tween(200)) { it })
    } ?: Modifier
    var drag by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 80.dp.toPx() }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                .clickable(interactionSource = null, indication = null, onClick = back)
        )
        Column(
            Modifier.align(Alignment.BottomCenter).then(slide).offset { IntOffset(0, drag.roundToInt()) }
                .fillMaxWidth().statusBarsPadding().padding(top = 24.dp)
                .then(if (tall) Modifier.fillMaxHeight() else Modifier)
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(p.bgSurface)
                .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                .imePadding().navigationBarsPadding(),
        ) {
            Box(
                Modifier.fillMaxWidth().height(24.dp).draggable(
                    rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) },
                    Orientation.Vertical,
                    onDragStopped = { velocity -> if (drag > threshold || velocity > 1500f) onDismiss() else drag = 0f },
                ),
                Alignment.Center,
            ) {
                Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(p.borderStrong))
            }
            if (header != null) Column(
                Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = header,
            )
            Column(
                Modifier.weight(1f, fill = tall).fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
            )
            if (footer != null) Column(
                Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = footer,
            )
        }
    }
}

/** One tappable choice inside a sheet. */
@Composable
fun SheetRow(
    icon: ImageVector,
    title: String,
    sub: String? = null,
    selected: Boolean = false,
    danger: Boolean = false,
    mono: Boolean = false,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    tile: Boolean = false,
    onClick: () -> Unit,
) {
    val p = pal()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).clip(shape)
            .background(if (selected) p.accent.copy(alpha = 0.16f) else if (tile) p.bgRaised.copy(alpha = 0.55f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 54.dp).padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = if (trailing == null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(p.bgRaised), Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (danger) p.danger else if (selected) p.accent else p.muted)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(title, 14, FontWeight.Medium, if (danger) p.danger else p.text, mono = mono, maxLines = if (tile) 2 else 1)
            if (sub != null) Txt(sub, 11, color = p.muted, maxLines = 1)
        }
        trailing?.invoke()
    }
}

/** Lays sheet choices out two per row so long menus stay short. An odd last item gets a full row. */
@Composable
fun SheetGrid(items: List<@Composable (Modifier) -> Unit>) {
    items.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { item -> item(Modifier.weight(1f)) }
        }
    }
}

/** Press and hold for 1.5s to confirm a destructive action. */
@Composable
fun HoldButton(label: String, onConfirmed: () -> Unit) {
    val p = pal()
    val prog = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var done by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(shape).background(p.bgRaised).border(1.dp, p.danger, shape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    if (done) return@detectTapGestures
                    val job = scope.launch {
                        prog.animateTo(1f, tween(1500, easing = LinearEasing))
                        done = true
                        onConfirmed()
                    }
                    tryAwaitRelease()
                    if (!done) {
                        job.cancel()
                        scope.launch { prog.snapTo(0f) }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(prog.value).background(p.danger.copy(alpha = 0.4f)))
        Txt(if (done) "Confirmed" else label, 14, FontWeight.SemiBold)
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val p = pal()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bgSurface,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton({ onConfirm(); onDismiss() }) { Text(confirm, color = p.danger) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

// ---------- helpers ----------

fun ago(t: Long): String {
    if (t <= 0) return "never"
    val s = (System.currentTimeMillis() - t) / 1000
    fun unit(n: Long, name: String) = "$n $name${if (n == 1L) "" else "s"} ago"
    return when {
        s < 60 -> "just now"
        s < 3600 -> unit(s / 60, "minute")
        s < 86400 -> unit(s / 3600, "hour")
        s < 86400L * 30 -> unit(s / 86400, "day")
        s < 86400L * 365 -> unit((s / (86400L * 30)).coerceAtMost(11), "month")
        else -> unit(s / (86400L * 365), "year")
    }
}

fun fmtSize(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GiB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "%.1f MiB".format(b / (1L shl 20).toDouble())
    b >= 1L shl 10 -> "%.1f KiB".format(b / (1L shl 10).toDouble())
    else -> "$b B"
}

fun stateColor(s: RepoState, p: Pal): Color = when (s) {
    RepoState.OK -> p.ok
    RepoState.DIVERGED, RepoState.CONFLICT, RepoState.ERROR -> p.danger
    else -> p.warn
}

fun needsAttention(s: RepoState) =
    s == RepoState.DIVERGED || s == RepoState.DIRTY || s == RepoState.CONFLICT || s == RepoState.AUTH || s == RepoState.ERROR

/** Switch between a few modes, sitting where the thumb is. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val p = pal()
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(p.bgApp).border(1.dp, p.border, shape).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (i == selected) p.bgRaised else Color.Transparent)
                    .clickable { onSelect(i) },
                Alignment.Center,
            ) {
                Txt(label, 13, FontWeight.SemiBold, if (i == selected) p.text else p.muted, maxLines = 1)
            }
        }
    }
}

/** Small caps title above a group of settings. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Txt(text.uppercase(), 11, FontWeight.Bold, pal().muted, modifier = modifier.padding(start = 4.dp, top = 8.dp))
}
