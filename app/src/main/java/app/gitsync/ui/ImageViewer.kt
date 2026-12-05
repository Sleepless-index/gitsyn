package app.gitsync.ui

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.gitsync.git.FileDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

private const val MAX_SIDE = 4096

private class Loaded(val drawable: Drawable?)

private fun decode(context: android.content.Context, file: File): Drawable? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val side = max(info.size.width, info.size.height)
            if (side > MAX_SIDE) decoder.setTargetSampleSize((side + MAX_SIDE - 1) / MAX_SIDE)
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val side = max(bounds.outWidth, bounds.outHeight)
        val opts = BitmapFactory.Options().apply { inSampleSize = max(1, (side + MAX_SIDE - 1) / MAX_SIDE) }
        BitmapFactory.decodeFile(file.path, opts)?.let { BitmapDrawable(context.resources, it) }
    }
}.getOrNull()

/**
 * Raster viewer: pinch to zoom, double tap to fill the screen, rotate for wide art,
 * single tap to hide the bars.
 */
@Composable
fun ImageViewer(repoPath: String, doc: FileDoc, onTap: () -> Unit) {
    val p = pal()
    val ctx = LocalContext.current
    val loaded by produceState<Loaded?>(null, doc.path, doc.stamp) {
        value = withContext(Dispatchers.IO) {
            val root = File(repoPath).canonicalFile
            val f = File(root, doc.path).canonicalFile
            Loaded(if (f.path.startsWith(root.path + File.separator)) decode(ctx, f) else null)
        }
    }
    val drawable = loaded?.drawable
    if (drawable == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            if (loaded == null) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = p.accent)
            else Txt("Can't preview this image", 14, color = p.muted)
        }
        return
    }

    var rotated by remember(doc.path) { mutableStateOf(false) }
    var scale by remember(doc.path) { mutableFloatStateOf(1f) }
    var offset by remember(doc.path) { mutableStateOf(Offset.Zero) }
    var touching by remember { mutableStateOf(false) }
    val w = drawable.intrinsicWidth.coerceAtLeast(1)
    val h = drawable.intrinsicHeight.coerceAtLeast(1)

    Column(Modifier.fillMaxSize().background(Color.Black).navigationBarsPadding()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            val shownW = if (rotated) h else w
            val shownH = if (rotated) w else h
            val fit = min(boxW / shownW, boxH / shownH)
            val fill = (max(boxW / shownW, boxH / shownH) / fit).coerceAtLeast(2f)

            fun clamp(o: Offset, s: Float): Offset {
                val x = max(0f, (shownW * fit * s - boxW) / 2)
                val y = max(0f, (shownH * fit * s - boxH) / 2)
                return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
            }
            val animated by animateFloatAsState(scale, if (touching) snap() else spring(), label = "zoom")

            Box(
                Modifier.fillMaxSize()
                    .pointerInput(doc.path, rotated, boxW, boxH) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            touching = true
                            scale = (scale * zoom).coerceIn(1f, 12f)
                            offset = clamp(offset + pan, scale)
                        }
                    }
                    .pointerInput(doc.path, rotated, boxW, boxH) {
                        detectTapGestures(
                            onTap = { onTap() },
                            onDoubleTap = {
                                touching = false
                                scale = if (scale > 1.01f) 1f else fill
                                offset = Offset.Zero
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                val density = LocalDensity.current
                val size = with(density) {
                    if (rotated) Modifier.requiredSize(boxH.toDp(), boxW.toDp()) else Modifier.fillMaxSize()
                }
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = animated; scaleY = animated
                        translationX = offset.x; translationY = offset.y
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        modifier = size.graphicsLayer { rotationZ = if (rotated) 90f else 0f },
                        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                        update = {
                            if (it.drawable !== drawable) {
                                it.setImageDrawable(drawable)
                                (drawable as? Animatable)?.start()
                            }
                        },
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(p.bgSurface).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("$w × $h", 12, color = p.muted, mono = true, modifier = Modifier.weight(1f))
            IconBtn(Icons.Default.RotateRight, p.text) { rotated = !rotated; scale = 1f; offset = Offset.Zero }
            IconBtn(if (scale > 1.01f) Icons.Default.FitScreen else Icons.Default.ZoomIn, p.text) {
                touching = false; scale = if (scale > 1.01f) 1f else 2.5f; offset = Offset.Zero
            }
        }
    }
}
