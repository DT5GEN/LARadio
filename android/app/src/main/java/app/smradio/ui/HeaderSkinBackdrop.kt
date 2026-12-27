package app.smradio.ui

import androidx.compose.animation.Crossfade
import app.smradio.text.photoCaption
import android.animation.ValueAnimator
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.skins.CollageLayout
import app.smradio.skins.HeaderVideo
import app.smradio.skins.LoadedPhoto
import app.smradio.skins.PolaroidLayout
import app.smradio.skins.SlowZoom
import app.smradio.skins.Zoom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Faded colours, like a photo that lay in the sun: the picture stays, the colours do not argue with the screen. */
private val faded = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.55f) })

private val PolaroidPaper = Color(0xFFEFE6D2)
private val PolaroidInk = Color(0xFF5A4A33)

/** The photos with their pictures decoded; a picture is null when its file is gone. */
private class ReadyPhotos(val photos: List<LoadedPhoto>, val images: List<ImageBitmap?>)

/**
 * [content] of [photos] once all of them are decoded; others take their place softly, with those before still seen
 * underneath (D-227): the header does not blink when the hour or the country changes.
 */
@Composable
private fun SoftChange(photos: List<LoadedPhoto>, modifier: Modifier, content: @Composable (ReadyPhotos) -> Unit) {
    // the value stays while the next photos are being decoded
    val ready by produceState<ReadyPhotos?>(null, photos) {
        value = ReadyPhotos(photos, withContext(Dispatchers.IO) { photos.map { decode(it.path) } })
    }
    Crossfade(ready, modifier, tween(CHANGE_MS), label = "photos") { if (it != null) content(it) }
}

private const val CHANGE_MS = 1_500

/** The photos of the header lying side by side as polaroids, each leaning its own way (D-151). */
@Composable
internal fun HeaderPolaroids(
    photos: List<LoadedPhoto>,
    modifier: Modifier = Modifier,
    liked: Set<String> = emptySet(),
    onOpen: (LoadedPhoto) -> Unit = {},
) = SoftChange(photos, modifier) { Polaroids(it.photos, it.images, Modifier.fillMaxSize(), liked, onOpen) }

@Composable
private fun Polaroids(photos: List<LoadedPhoto>, images: List<ImageBitmap?>, modifier: Modifier, liked: Set<String>, onOpen: (LoadedPhoto) -> Unit) {
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(modifier) {
        val aspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
        val frames = remember(photos, aspect) { PolaroidLayout.frames(photos.size, seedOf(photos), aspect) }
        // holding a card opens it big (D-155, a small surprise: not described anywhere)
        Box(Modifier.matchParentSize().pointerInput(frames) {
            detectTapGestures(onLongPress = { at ->
                PolaroidLayout.indexAt(frames, at.x / size.width, at.y / size.height, aspect)?.let {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpen(photos[it])
                }
            })
        })
        for ((i, frame) in frames.withIndex()) {
            val photo = photos[i]
            // its file is gone: no empty frame with a caption (D-167)
            val image = images[i] ?: continue
            Column(
                Modifier
                    .offset(x = maxWidth * frame.left, y = maxHeight * frame.top)
                    .width(maxWidth * frame.size)
                    .rotate(frame.angle)
                    .background(PolaroidPaper)
                    .padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 1.dp),
            ) {
                Image(
                    image, contentDescription = null, contentScale = ContentScale.Crop, colorFilter = faded,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
                LikedText(
                    photo.photo.title in liked, photoCaption(photo.photo.caption), PolaroidInk,
                    TextStyle(fontFamily = FontFamily.Monospace, fontSize = 7.sp, lineHeight = 9.sp), Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

/**
 * The photos side by side across the whole header, dimmed, divided by dark slanted gaps (06.12: without them two skies
 * read as one picture), with scan lines; the bottom fades into the list.
 */
@Composable
internal fun HeaderCollage(photos: List<LoadedPhoto>, modifier: Modifier = Modifier, onOpen: (LoadedPhoto) -> Unit = {}) =
    SoftChange(photos, modifier) { Collage(it.photos, it.images, Modifier.fillMaxSize(), onOpen) }

@Composable
private fun Collage(photos: List<LoadedPhoto>, images: List<ImageBitmap?>, modifier: Modifier, onOpen: (LoadedPhoto) -> Unit) {
    val slices = remember(photos) { CollageLayout.slices(photos.size, seedOf(photos)) }
    val bg = Bg
    val haptic = LocalHapticFeedback.current
    // holding one of the photos opens it big (D-155)
    Box(modifier.pointerInput(slices) {
        detectTapGestures(onLongPress = { at ->
            val quads = CollageLayout.quads(slices, size.width.toFloat(), size.height.toFloat(), gap = COLLAGE_GAP.toPx())
            CollageLayout.indexAt(quads, at.x, at.y, size.height.toFloat())?.let {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onOpen(photos[it])
            }
        })
    }) {
        Canvas(Modifier.fillMaxSize()) {
            val quads = CollageLayout.quads(slices, size.width, size.height, gap = COLLAGE_GAP.toPx())
            for ((q, image) in quads.zip(images)) {
                val outline = Path().apply {
                    moveTo(q.topLeft, 0f)
                    lineTo(q.topRight, 0f)
                    lineTo(q.bottomRight, size.height)
                    lineTo(q.bottomLeft, size.height)
                    close()
                }
                clipPath(outline) {
                    val left = minOf(q.topLeft, q.bottomLeft)
                    val right = maxOf(q.topRight, q.bottomRight)
                    if (image == null) drawRect(EmptyPhoto, alpha = COLLAGE_ALPHA) else drawCropped(image, left, right)
                }
            }
            var y = 0f
            while (y < size.height) {
                drawLine(Color.Black.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += 3.dp.toPx()
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.7f to Color.Transparent, 1f to bg.copy(alpha = 0.7f))))
    }
}

private val COLLAGE_GAP = 3.dp
private const val COLLAGE_ALPHA = 0.42f
private val EmptyPhoto = Color(0xFF1C1C1C)

/** The middle of [image] filling [left]..[right] over the full height, like ContentScale.Crop. */
private fun DrawScope.drawCropped(image: ImageBitmap, left: Float, right: Float) {
    val dstW = right - left
    val dstH = size.height
    if (dstW <= 0f || dstH <= 0f) return
    val dstAspect = dstW / dstH
    val srcAspect = image.width.toFloat() / image.height
    val srcW = if (srcAspect > dstAspect) image.height * dstAspect else image.width.toFloat()
    val srcH = if (srcAspect > dstAspect) image.height.toFloat() else image.width / dstAspect
    drawImage(
        image,
        srcOffset = IntOffset(((image.width - srcW) / 2).toInt(), ((image.height - srcH) / 2).toInt()),
        srcSize = IntSize(srcW.toInt().coerceAtLeast(1), srcH.toInt().coerceAtLeast(1)),
        dstOffset = IntOffset(left.toInt(), 0),
        dstSize = IntSize(dstW.toInt(), dstH.toInt()),
        alpha = COLLAGE_ALPHA,
        colorFilter = faded,
    )
}

/** The photo decoded off the main thread; null until it is ready or when its file is gone. */
@Composable
private fun rememberPhoto(path: String): ImageBitmap? = key(path) {
    val image by produceState<ImageBitmap?>(null) { value = withContext(Dispatchers.IO) { decode(path) } }
    image
}

private fun decode(path: String): ImageBitmap? = try {
    BitmapFactory.decodeFile(path)?.asImageBitmap()
} catch (_: Exception) {
    null
}

/** The same photos are laid out the same way every time (no jumping on recomposition or rotation). */
private fun seedOf(photos: List<LoadedPhoto>): Long = photos.joinToString("|") { it.photo.title }.hashCode().toLong()

/**
 * A header photo held open big (D-155): a polaroid in the middle of the screen with the photo in its own colours, the
 * place, ♥ and who took it. A tap anywhere (or back) puts it away; the heart takes its own taps. Drawn inside the
 * screen, so the CRT effect lies over it too. [videoLayer] draws the video of the place over the photo (D-176) and tells
 * when it is seen: then its own caption and author are named.
 */
@Composable
internal fun PhotoViewer(
    view: PhotoView?,
    liked: Set<String>,
    onLike: () -> Unit,
    onClose: () -> Unit,
    videoLayer: @Composable (HeaderVideo, onPlaying: (Boolean) -> Unit) -> Unit = { _, _ -> },
) {
    // the card shrinks away as a picture of itself: the photo and the player are let go at once
    CapturedAnimatedVisibility(
        visible = view != null,
        enter = fadeIn() + scaleIn(initialScale = 0.5f),
        exit = fadeOut() + scaleOut(targetScale = 0.5f),
    ) {
        val shown = view ?: return@CapturedAnimatedVisibility
        BackHandler(onBack = onClose)
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Bg.copy(alpha = if (CAN_BLUR) 0.6f else 0.92f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            // the small copy may be gone while the big one is on its way: the card appears with its picture (D-167)
            val small = rememberPhoto(shown.photo.path)
            val big = shown.largePath?.let { rememberPhoto(it) }
            val image = big ?: small ?: return@BoxWithConstraints
            val aspect = image.width.toFloat() / image.height.coerceAtLeast(1)
            // on a lying phone the height decides: the place, the heart and the author stay on the screen
            val cardWidth = (maxHeight - CARD_MARGIN * 2 - CARD_TEXT).coerceAtLeast(80.dp) * aspect + CARD_PAPER * 2
            Column(
                Modifier.padding(CARD_MARGIN).widthIn(max = cardWidth).rotate(-1.5f).background(PolaroidPaper)
                    .padding(start = CARD_PAPER, end = CARD_PAPER, top = CARD_PAPER, bottom = 8.dp),
            ) {
                var playing by remember(shown.video) { mutableStateOf(false) }
                val seen = shown.video?.takeIf { playing }
                val zoom = rememberSlowZoom(shown.photo.photo.title)
                Box(Modifier.fillMaxWidth().aspectRatio(aspect).clipToBounds().testTag(PHOTO_FRAME)) {
                    Image(
                        image, contentDescription = photoCaption(shown.photo.photo.caption), contentScale = ContentScale.Fit,
                        // read while drawing: the screen is not composed again on every frame
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            val z = zoom()
                            scaleX = z.scale
                            scaleY = z.scale
                            translationX = z.dx * size.width
                            translationY = z.dy * size.height
                        },
                    )
                    shown.video?.let { videoLayer(it) { on -> playing = on } }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SignText(seen?.let { "▶ " + photoCaption(it.clip.caption) } ?: photoCaption(shown.photo.photo.caption), color = PolaroidInk, style = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp), modifier = Modifier.weight(1f))
                    val on = shown.photo.photo.title in liked
                    Heart(on, 28.sp, red = LikeRed, empty = PolaroidInk, modifier = Modifier.clickable(onClick = onLike).padding(horizontal = 6.dp))
                }
                Text(
                    seen?.let { "${it.author} · ${it.license}" } ?: "${shown.photo.photo.author} · ${shown.photo.photo.license}", color = PolaroidInk.copy(alpha = 0.7f),
                    fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val CARD_MARGIN = 20.dp
private val CARD_PAPER = 10.dp
/** the paper above the photo and, below it, the line with the heart and two lines for the author */
private val CARD_TEXT = 100.dp

/** The slow move over the open photo (D-168); it stands still when the phone has animations turned off. */
@Composable
private fun rememberSlowZoom(title: String): () -> Zoom {
    val seed = title.hashCode().toLong()
    if (!ValueAnimator.areAnimatorsEnabled()) return remember { { SlowZoom.at(0f, 0) } }
    val phase = rememberInfiniteTransition(label = "photo").animateFloat(
        0f, 1f, infiniteRepeatable(tween(SlowZoom.LOOP_MS, easing = LinearEasing)), label = "phase",
    )
    return remember(seed, phase) { { SlowZoom.at(phase.value, seed) } }
}

/** test tag of the frame the big photo moves in */
internal const val PHOTO_FRAME = "photo-frame"

private val LikeRed = Color(0xFFD64545)
