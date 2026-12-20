package app.smradio.skins

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import okhttp3.OkHttpClient
import java.io.File

/**
 * Players for the video in an open polaroid (D-176). They have a picture renderer only: the sound track is not even
 * decoded and the audio focus is never asked for, so the radio plays on. Only the needed part of a file is read, by
 * range requests, and kept in the cache, up to [CACHE_BYTES].
 */
@OptIn(UnstableApi::class)
class VideoPlayers(context: Context, private val http: OkHttpClient) {
    private val app = context.applicationContext

    /** made with the first video: one for the folder, for as long as the app lives */
    private val cache by lazy {
        SimpleCache(File(app.cacheDir, "skins/video"), LeastRecentlyUsedCacheEvictor(CACHE_BYTES), StandaloneDatabaseProvider(app))
    }

    /** A player getting ready to show [video] in a circle; whoever asked releases it. */
    fun create(video: HeaderVideo): ExoPlayer {
        val source = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(http).setUserAgent(CommonsPhotoRepository.USER_AGENT))
            // the system may clear the cache while the app lives (D-167)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val pictureOnly = RenderersFactory { handler, listener, _, _, _ ->
            arrayOf(
                MediaCodecVideoRenderer.Builder(app).setMediaCodecSelector(MediaCodecSelector.DEFAULT).setAllowedJoiningTimeMs(JOINING_MS)
                    .setEventHandler(handler).setEventListener(listener).setMaxDroppedFramesToNotify(MAX_DROPPED).build(),
            )
        }
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(video.clip.startSec * 1000L).setEndPositionMs(video.clip.endSec * 1000L).build()
        return ExoPlayer.Builder(app, pictureOnly, DefaultMediaSourceFactory(source)).build().apply {
            setMediaItem(MediaItem.Builder().setUri(video.url).setClippingConfiguration(clipping).build())
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }

    private companion object {
        const val CACHE_BYTES = 100 * 1024 * 1024L
        const val JOINING_MS = 5_000L
        const val MAX_DROPPED = 50
    }
}
