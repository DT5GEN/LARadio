package app.smradio.ui

import android.animation.ValueAnimator
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import app.smradio.debug.DebugLog
import app.smradio.skins.HeaderVideo
import app.smradio.skins.VideoPlayers
import kotlinx.coroutines.delay

/**
 * The [video] over the open photo, without a sound (D-176): the photo is seen first, then the picture begins to move.
 * The player lives only while the photo is open and the app is on the screen. [onPlaying]: the video is seen, or gone.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun PhotoVideo(video: HeaderVideo, players: VideoPlayers, onPlaying: (Boolean) -> Unit) {
    // somebody who turned animations off wants no moving pictures
    if (!ValueAnimator.areAnimatorsEnabled()) return
    var waited by remember(video) { mutableStateOf(false) }
    var drawn by remember(video) { mutableStateOf(false) }
    var aspect by remember(video) { mutableFloatStateOf(16f / 9f) }
    val seen = waited && drawn
    val tell by rememberUpdatedState(onPlaying)
    LaunchedEffect(video) {
        delay(PHOTO_FIRST_MS)
        waited = true
    }
    LaunchedEffect(seen) {
        if (seen) DebugLog.i("Skin", "видео играет: ${video.clip.caption}")
        tell(seen)
    }
    DisposableEffect(video) { onDispose { tell(false) } }
    val alpha by animateFloatAsState(if (seen) 1f else 0f, tween(FADE_MS), label = "video")
    val context = androidx.compose.ui.platform.LocalContext.current
    // a TextureView, unlike a SurfaceView, can be tilted with the card and fade in
    val texture = remember(video) { TextureView(context) }
    LifecycleStartEffect(video) {
        val player = players.create(video)
        player.setVideoTextureView(texture)
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { drawn = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onPlayerError(error: PlaybackException) {
                DebugLog.w("Skin", "видео «${video.clip.caption}» не играет: ${error.errorCodeName} ${error.cause?.message ?: ""}")
                drawn = false
            }
        })
        onStopOrDispose {
            player.release()
            drawn = false
        }
    }
    // the video fills the frame of the photo, what does not fit is cut off
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().graphicsLayer { this.alpha = alpha }, contentAlignment = Alignment.Center) {
        val wide = maxWidth / maxHeight < aspect
        val size = if (wide) Modifier.requiredSize(maxHeight * aspect, maxHeight) else Modifier.requiredSize(maxWidth, maxWidth / aspect)
        AndroidView({ texture }, size)
    }
}

/** the photo is seen this long before the video takes its place */
private const val PHOTO_FIRST_MS = 1_500L
private const val FADE_MS = 900
