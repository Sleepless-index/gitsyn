package app.gitsync.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gitsync.data.CommitItem

/** Author picture, with the initial shown while loading or when there is none. */
@Composable
fun Avatar(vm: AppViewModel, commit: CommitItem, size: Int) {
    val p = pal()
    val bmp by produceState<Bitmap?>(null, commit.email) { value = vm.avatar(commit) }
    Box(Modifier.size(size.dp).clip(CircleShape).background(p.accent), Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), commit.author, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Txt(commit.author.take(1).uppercase(), size / 2, FontWeight.Bold, Color.White)
    }
}
