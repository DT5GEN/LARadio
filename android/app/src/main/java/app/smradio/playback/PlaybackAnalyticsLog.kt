package app.smradio.playback

import app.smradio.debug.DebugLog

/**
 * Connection, format and decoder events straight from ExoPlayer, written to the log (D-130, moved out of
 * PlaybackService). [current]: the name of what plays now, for the lines that mention it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackAnalyticsLog(
    private val output: () -> String,
    /** the sound is lost again and again: kind of sound, decoder ([LostSound.series]) */
    private val onSeries: (mime: String, decoder: String) -> Unit = { _, _ -> },
    private val current: () -> String,
) : androidx.media3.exoplayer.analytics.AnalyticsListener {
    private var lastBw = 0L
    private val stutter = UnderrunWatch()
    private var stutterOf: String? = null
    private val lost = LostSound()
    /** format and decoder of what is decoded now: the next song is read ahead, so near its start they are already its own */
    private var format: androidx.media3.common.Format? = null
    private var decoder = "—"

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
        this.format = format
        DebugLog.i("Audio", "формат звука: ${format.sampleMimeType} · кодек ${format.codecs ?: "—"} · ${format.channelCount} кан · ${format.sampleRate} Гц · ${format.bitrate / 1000} кбит/с · ${current()}")
    }

    override fun onAudioDecoderInitialized(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        decoder = decoderName
        DebugLog.i("Audio", "декодер: $decoderName (запуск $initializationDurationMs мс)")
    }

    override fun onAudioSinkError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioSinkError: Exception) {
        if (audioSinkError is androidx.media3.exoplayer.audio.AudioSink.UnexpectedDiscontinuityException) {
            val us = audioSinkError.actualPresentationTimeUs - audioSinkError.expectedPresentationTimeUs
            lost.onJump(android.os.SystemClock.elapsedRealtime(), us)?.let { sayLost(it, current()) }
            val mime = format?.sampleMimeType
            if (lost.series && mime != null) onSeries(mime, decoder)
            return
        }
        DebugLog.e("Audio", "ошибка вывода звука", audioSinkError)
    }

    /** [name] stops playing, or its decoder is replaced: the jumps not written yet. */
    fun onSongOver(name: String) {
        lost.flush()?.let { sayLost(it, name) }
    }

    private fun sayLost(r: LostSound.Report, name: String) {
        val frames = LostSound.frames(r.ms, format?.sampleMimeType, format?.sampleRate ?: 0)?.let { " (кадров ≈ $it)" }.orEmpty()
        DebugLog.w("Audio", "звук теряется: разрывов ${r.jumps}, потеряно ${r.ms} мс$frames · $name · декодер $decoder · вывод: ${output()}")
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
