package app.smradio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import app.smradio.playback.MediaIds
import app.smradio.playback.OpenedFiles
import app.smradio.playback.rec.Recording
import app.smradio.playback.rec.RecordingStore
import app.smradio.playback.rec.TrackRecorder
import app.smradio.schedule.RunningShows
import app.smradio.schedule.ScheduleStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** Recording: songs from the air, shows by schedule, the list of what is recorded. */
@OptIn(UnstableApi::class)
class RecordingParts(context: Context, http: OkHttpClient, songs: SongParts, scope: CoroutineScope) {
    val store = RecordingStore(context)
    /** files of the listener's own that another app has asked to play */
    val opened = OpenedFiles(look = OpenedFiles.lookIn(context))
    /** all that is played as a recording */
    val playable: List<Recording> get() = store.items.value + opened.items.value

    fun find(mediaId: String?): Recording? = MediaIds.recordingId(mediaId)?.let { id -> playable.find { it.id == id } }

    // a whole-song recording asks the lyrics database how long the song is, to stop near its end when the station
    // sends no next title (D-136); the answer is usually already cached by the lyrics look-ahead
    val recorder = TrackRecorder(
        context, store, http,
        songLength = { title, done -> scope.launch(Dispatchers.IO) { done(songs.lengthMs(title)) } },
        likedAgain = { title -> scope.launch(Dispatchers.IO) { songs.saveLiked(title) } },
    )
    val schedule = ScheduleStore(context)
    /** scheduled recordings running now, for the screens (D-135) */
    val runningShows = RunningShows()

    /** a song or a broadcast is being recorded, or is waited for: the app must not close now */
    val busy: Boolean get() = recorder.state.value.let { it.recording || it.armed || it.background != null } || runningShows.running.value.isNotEmpty()
}
