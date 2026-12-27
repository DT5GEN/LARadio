package app.smradio.playback

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Files of the listener that another app has handed over to be played (D-237). They play the way a recording does, but
 * are neither copied nor written down: the other app lets them be read only for a while, so after a restart they are gone.
 */
class OpenedFiles(private val now: () -> Long = System::currentTimeMillis, private val look: (String) -> Look) {
    sealed interface Look {
        data class Good(val name: String, val size: Long, val durationMs: Long, val title: String? = null, val artist: String? = null) : Look
        /** it may not be read, or is not there any more */
        data object Lost : Look
        data object NotAudio : Look
    }

    /** [files] can be played; the others cannot, for one reason or the other */
    data class Result(val files: List<Recording>, val lost: Int = 0, val notAudio: Int = 0)

    private val _items = MutableStateFlow<List<Recording>>(emptyList())
    val items: StateFlow<List<Recording>> = _items.asStateFlow()

    /** Blocking (disk). */
    fun open(uris: List<String>): Result {
        val seen = uris.distinct().take(MOST).map { it to look(it) }
        val files = seen.mapNotNull { (uri, look) -> (look as? Look.Good)?.let { recording(uri, it) } }.distinctBy { it.id }
        // the address may be a new one, the file is the same
        _items.value = files + _items.value.filter { old -> files.none { it.id == old.id } }.take(MOST)
        return Result(files, seen.count { it.second == Look.Lost }, seen.count { it.second == Look.NotAudio })
    }

    private fun recording(uri: String, f: Look.Good) = Recording(
        // the same for the same file opened again: what the listener has set for its text is found by it
        id = MediaIds.OPENED + "%08x".format("${f.name}|${f.size}|${f.durationMs}".hashCode()),
        uri = uri, fileName = f.name,
        title = (f.title?.trim()?.takeIf { it.isNotEmpty() } ?: f.name.substringBeforeLast('.')).replace(NUMBER, "").replace('_', ' ').trim().ifEmpty { f.name },
        artist = f.artist?.trim()?.takeIf { it.isNotEmpty() },
        timeMs = now(), sizeBytes = f.size, durationSec = (f.durationMs / 1000).toInt(), partial = f.durationMs <= 0, kind = KIND,
    )

    companion object {
        const val KIND = "opened"
        const val MOST = 100
        private const val TAKEN = "app.smradio.files-taken"
        /** the number on the disk, "05_Song", "05. Song": with it the text is not found */
        private val NUMBER = Regex("^\\d{1,3}\\s*[._-]+\\s*(?=\\D)")

        /**
         * The files [intent] asks to play, given out once (see SharedStationViewModel.addressOf). Null: it is about something
         * else. Only what another app shows by a content address: the app's own files are not to be reached from outside.
         */
        fun asked(intent: Intent?, restored: Boolean, own: String): List<String>? {
            if (intent == null || restored || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
            val uris = when (intent.action) {
                Intent.ACTION_VIEW -> listOfNotNull(intent.data).filter { it.scheme == "content" }.ifEmpty { return null } + clip(intent)
                Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)).ifEmpty { clip(intent) }
                Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filterNotNull().ifEmpty { clip(intent) }
                else -> return null
            }
            if (intent.getBooleanExtra(TAKEN, false)) return null
            intent.putExtra(TAKEN, true)
            return uris.filter { it.scheme == "content" && it.authority?.substringAfter('@').let { a -> a != own && a?.startsWith("$own.") != true } }.map { it.toString() }.distinct()
        }

        private fun clip(intent: Intent): List<Uri> = intent.clipData?.let { c -> List(c.itemCount) { c.getItemAt(it).uri }.filterNotNull() }.orEmpty()

        /** Reads the name and the tags of a file. */
        fun lookIn(context: Context): (String) -> Look = { address ->
            val uri = address.toUri()
            try {
                val (name, size) = nameOf(context, uri)
                context.contentResolver.openAssetFileDescriptor(uri, "r").use { fd -> if (fd == null) Look.Lost else tags(fd.fileDescriptor, fd.startOffset, fd.length, name, size) }
            } catch (e: Exception) {
                // no permission, no file, or the app that has it is gone
                DebugLog.w("Open", "файл не открыть: ${e.javaClass.simpleName} ${e.message}")
                Look.Lost
            }
        }

        private fun nameOf(context: Context, uri: Uri): Pair<String, Long> {
            val row = try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (!c.moveToFirst()) null else (c.getString(0) to (if (c.isNull(1)) 0L else c.getLong(1)))
                }
            } catch (_: Exception) {
                null
            }
            return (row?.first?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()) to (row?.second ?: 0L)
        }

        private fun tags(fd: java.io.FileDescriptor, from: Long, length: Long, name: String, size: Long): Look {
            val mmr = MediaMetadataRetriever()
            return try {
                if (length >= 0) mmr.setDataSource(fd, from, length) else mmr.setDataSource(fd)
                fun tag(key: Int) = mmr.extractMetadata(key)
                if (tag(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == null) Look.NotAudio
                else Look.Good(name, size, tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0, tag(MediaMetadataRetriever.METADATA_KEY_TITLE), tag(MediaMetadataRetriever.METADATA_KEY_ARTIST))
            } catch (e: RuntimeException) {
                DebugLog.w("Open", "не звук: ${e.message}")
                // what comes through a pipe cannot be looked into beforehand, the player will say
                if (length < 0 && size <= 0) Look.Good(name, size, 0) else Look.NotAudio
            } finally {
                mmr.release()
            }
        }
    }
}
