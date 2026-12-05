package app.smradio.playback.rec

import app.smradio.debug.DebugLog
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/** Passes everything through unchanged and shows the raw bytes to [TrackRecorder.Tap], one [TrackRecorder.Tap.Connection] per open. */
@UnstableApi
class IcyTeeDataSource(private val upstream: DataSource, private val tap: TrackRecorder.Tap) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    private var opened = 0L
    private var bytesIn = 0L
    private var connection: TrackRecorder.Tap.Connection? = null

    override fun open(dataSpec: DataSpec): Long {
        val url = dataSpec.uri.toString()
        val t0 = SystemClock.elapsedRealtime()
        DebugLog.i("Stream", "подключение → $url")
        val length = try {
            upstream.open(dataSpec)
        } catch (e: Exception) {
            val cancelled = generateSequence<Throwable>(e) { it.cause }.any { it is java.io.InterruptedIOException || it is InterruptedException }
            if (cancelled) DebugLog.i("Stream", "подключение отменено (${SystemClock.elapsedRealtime() - t0} мс, смена станции) → $url")
            else DebugLog.e("Stream", "не удалось подключиться (${SystemClock.elapsedRealtime() - t0} мс) → $url", e)
            throw e
        }
        opened = SystemClock.elapsedRealtime()
        bytesIn = 0
        val h = upstream.responseHeaders
        fun hv(n: String) = h.entries.firstOrNull { it.key.equals(n, true) }?.value?.firstOrNull()
        DebugLog.i(
            "Stream",
            "соединено за ${opened - t0} мс · ${hv("content-type")} · icy-name=${hv("icy-name")} · icy-br=${hv("icy-br")} · metaint=${hv("icy-metaint")} · сервер=${hv("server")} → $url"
        )
        connection = tap.onOpen(h, url, dataSpec.position)
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = upstream.read(buffer, offset, length)
        if (n > 0) { bytesIn += n; connection?.onBytes(buffer, offset, n) }
        return n
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        connection?.onClose()
        connection = null
        if (opened != 0L) {
            val sec = (SystemClock.elapsedRealtime() - opened) / 1000.0
            DebugLog.i("Stream", "поток закрыт: получено ${bytesIn / 1024} КБ за ${"%.1f".format(sec)} с → ${upstream.uri}")
            opened = 0L
        }
        upstream.close()
    }
}
