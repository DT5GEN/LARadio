package app.smradio.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.skins.CollageLayout
import app.smradio.skins.LoadedPhoto
import app.smradio.skins.PolaroidLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Faded colours, like a photo that lay in the sun: the picture stays, the colours do not argue with the screen. */
private val faded = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.55f) })

private val PolaroidPaper = Color(0xFFEFE6D2)
private val PolaroidInk = Color(0xFF5A4A33)

/** The photos of the header lying side by side as polaroids, each leaning its own way (D-151). */
@Composable
internal fun HeaderPolaroids(photos: List<LoadedPhoto>, modifier: Modifier = Modifier) {
    val frames = remember(photos) { PolaroidLayout.frames(photos.size, seedOf(photos)) }
    BoxWithConstraints(modifier) {
        for ((photo, frame) in photos.zip(frames)) {
            Column(
                Modifier
                    .offset(x = maxWidth * frame.left, y = maxHeight * frame.top)
                    .width(maxWidth * frame.size)
                    .rotate(frame.angle)
                    .background(PolaroidPaper)
                    .padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 1.dp),
            ) {
                PhotoImage(photo, Modifier.fillMaxWidth().aspectRatio(1f))
                Text(
                    photo.photo.caption, color = PolaroidInk, fontFamily = FontFamily.Monospace, fontSize = 7.sp, lineHeight = 9.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

/** The photos side by side across the whole header, dimmed, with scan lines; the bottom fades into the list. */
@Composable
internal fun HeaderCollage(photos: List<LoadedPhoto>, modifier: Modifier = Modifier) {
    val slices = remember(photos) { CollageLayout.slices(photos.size, seedOf(photos)) }
    val bg = Bg
    Box(modifier) {
        Row(Modifier.fillMaxSize().alpha(0.42f)) {
            for ((photo, share) in photos.zip(slices)) PhotoImage(photo, Modifier.weight(share).fillMaxHeight())
        }
        Canvas(Modifier.fillMaxSize()) {
            var y = 0f
            while (y < size.height) {
                drawLine(Color.Black.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += 3.dp.toPx()
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to bg)))
    }
}

@Composable
private fun PhotoImage(photo: LoadedPhoto, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, photo.path) { value = withContext(Dispatchers.IO) { decode(photo.path) } }
    Box(modifier.background(Color(0xFF1C1C1C))) {
        image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, colorFilter = faded, modifier = Modifier.fillMaxSize()) }
    }
}

private fun decode(path: String): ImageBitmap? = try {
    BitmapFactory.decodeFile(path)?.asImageBitmap()
} catch (_: Exception) {
    null
}

/** The same photos are laid out the same way every time (no jumping on recomposition or rotation). */
private fun seedOf(photos: List<LoadedPhoto>): Long = photos.joinToString("|") { it.photo.title }.hashCode().toLong()
