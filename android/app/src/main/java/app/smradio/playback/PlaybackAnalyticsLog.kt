package app.smradio.playback

import app.smradio.debug.DebugLog

/**
 * Connection, format and decoder events straight from ExoPlayer, written to the log (D-130, moved out of
 * PlaybackService). [current]: the name of what plays now, for the lines that mention it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackAnalyticsLog(private val output: () -> String, private val current: () -> String) : androidx.media3.exoplayer.analytics.AnalyticsListener {
    private var lastBw = 0L
    private val stutter = UnderrunWatch()
    private var stutterOf: String? = null

    override fun onBandwidthEstimate(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastBw < 15_000L) return
        lastBw = now
        DebugLog.i("Net", "оценка скорости: ${bitrateEstimate / 1000} кбит/с (загружено ${totalBytesLoaded / 1024} КБ за $totalLoadTimeMs мс)")
    }

    override fun onAudioInputFormatChanged(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        format: androidx.media3.common.Format,
        decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
    ) {
        DebugLog.i("Audio", "формат звука: ${format.sampleMimeType} · кодек ${format.codecs ?: "—"} · ${format.channelCount} кан · ${format.sampleRate} Гц · ${format.bitrate / 1000} кбит/с · ${current()}")
    }

    override fun onAudioDecoderInitialized(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        DebugLog.i("Audio", "декодер: $decoderName (запуск $initializationDurationMs мс)")
    }

    override fun onAudioSinkError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioSinkError: Exception) {
        DebugLog.e("Audio", "ошибка вывода звука", audioSinkError)
    }

    override fun onAudioCodecError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioCodecError: Exception) {
        DebugLog.e("Audio", "ошибка декодера звука", audioCodecError)
    }

    override fun onAudioUnderrun(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
        DebugLog.w("Audio", "нехватка данных звука (underrun): буфер $bufferSizeMs мс, пауза подачи $elapsedSinceLastFeedMs мс")
        val name = current()
        if (name != stutterOf) { stutterOf = name; stutter.reset() }
        stutter.onUnderrun(android.os.SystemClock.elapsedRealtime())?.let {
            DebugLog.w("Audio", "звук прерывается: нехваток подряд $it · $name · вывод: ${output()}")
        }
    }

    override fun onLoadError(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
        mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
        error: java.io.IOException,
        wasCanceled: Boolean,
    ) {
        DebugLog.e("Stream", "ошибка загрузки (отмена=$wasCanceled) ${loadEventInfo.uri}", error)
    }
}
