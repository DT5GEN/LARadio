package app.smradio.playback

import app.smradio.text.SearchWords
import app.smradio.text.genreName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.ui.UiPalette
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The media session's library side (D-130, moved out of PlaybackService): the go-live command, the Android Auto
 * browse tree ([LibraryTree]), resuming after process death, and turning play requests into playable items
 * ([PlayRequest]). It reaches the service only through [Host].
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackLibraryCallback(private val host: Host) : MediaLibrarySession.Callback {
    /** what the callback may use of the service */
    interface Host {
        val context: Context
        val container: AppContainer
        val scope: CoroutineScope
        val handler: Handler
        /** the player now (it is rebuilt when the buffer profile changes) */
        fun player(): Player
        fun quality(): QualityPref
        fun nameOf(id: String?): String
        fun goLive()
        fun resetStationState(id: String?)
        fun playableIds(): Set<String>
        /** REC / TXT in the notification and on the lock screen ([SessionButtonsController]); false: not ours */
        fun sessionButton(action: String): Boolean
        /** the colours of the interface: the covers of what plays are drawn in them ([RetroArtwork]) */
        fun palette(): UiPalette
    }

    private val repo get() = host.container.network.catalog
    private var setToken = 0


    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            .add(SessionCommand(PlaybackService.CMD_GO_LIVE, Bundle.EMPTY))
            .apply { SessionButtonsController.COMMANDS.forEach { add(SessionCommand(it, Bundle.EMPTY)) } }
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction == PlaybackService.CMD_GO_LIVE) {
            host.goLive()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        if (host.sessionButton(customCommand.customAction)) return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        // Android Auto and other browsers: favorites, genres, recordings (LibraryTree, plain Kotlin)
        val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        host.scope.launch {
            val favorites = host.container.prefs.favorites.first()
            val recs = host.container.recording.store.items.value.filter { !it.broken }
                .map { LibraryTree.Rec(it.id, it.title, it.artist ?: it.stationName, it.timeMs) }
            val nodes = LibraryTree.page(LibraryTree.children(parentId, repo.current, favorites, recs) { host.context.genreName(it) }, page, pageSize)
            val fav = host.context.getString(R.string.auto_favorites)
            val saved = host.context.getString(R.string.auto_recordings)
            result.set(LibraryResult.ofItemList(ImmutableList.copyOf(nodes.map { it.toMediaItem(fav, saved) }), params))
        }
        return result
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val recording = host.container.recording.store.items.value.find { MediaIds.recording(it.id) == mediaId }
        val station = repo.current.stations.find { it.id == mediaId }
        return Futures.immediateFuture(
            when {
                recording != null -> LibraryResult.ofItem(recording.toMediaItem(host.palette()), null)
                station != null -> LibraryResult.ofItem(station.toMediaItem(null, host.palette()), null)
                else -> LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
        )
    }

    /**
     * Play pressed on a headset, in the car or in the system media controls while the app process was dead:
     * Media3 asks what to resume. The last station is resolved like any other request.
     */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        host.scope.launch {
            val last = host.container.prefs.lastPlayed.first()
            val plan = last?.restore(host.playableIds())
            if (last == null || plan == null) {
                result.setException(UnsupportedOperationException("nothing to resume"))
                return@launch
            }
            val resolved = resolve(plan.ids.map { MediaItem.Builder().setMediaId(it).build() })
            val index = resolved.indexOfFirst { it.mediaId == last.stationId }.coerceAtLeast(0)
            DebugLog.i("Library", "возобновление после перезапуска: ${host.nameOf(last.stationId)} от ${controller.packageName}")
            val start = if (MediaIds.isRecording(last.stationId) && last.positionMs > 0) last.positionMs else C.TIME_UNSET
            result.set(MediaSession.MediaItemsWithStartPosition(resolved, index, start))
        }
        return result
    }

    /** Controllers send items with only a mediaId (a voice request: only words); [PlayRequest] picks the source. */
    private fun resolve(mediaItems: List<MediaItem>): MutableList<MediaItem> {
        val asks = mediaItems.map { PlayRequest.Ask(it.mediaId, it.requestMetadata.searchQuery?.toString()) }
        val r = PlayRequest.resolve(asks, repo.full.stations, host.container.recording.store.items.value, host.quality(), if (asks.any { it.query != null }) SearchWords.of(host.context) else StationSearch.Words())
        for ((query, id) in r.voice) DebugLog.i("Library", "голосовой запрос «$query» → ${id?.let { host.nameOf(it) } ?: "ничего"}")
        if (r.dropped > 0) DebugLog.w("Library", "при подготовке списка отброшено ${r.dropped} из ${mediaItems.size} станций (нет в каталоге или без потока)")
        val palette = host.palette()
        return r.entries.map { it.toMediaItem(palette) }.toMutableList()
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        DebugLog.i("Library", "добавление элементов: ${mediaItems.size} (${host.nameOf(mediaItems.firstOrNull()?.mediaId)}…) от ${controller.packageName}")
        host.resetStationState(mediaItems.firstOrNull()?.mediaId)
        return Futures.immediateFuture(resolve(mediaItems))
    }

    /**
     * The chosen station is found again by its id after the list was resolved: when the service had to drop some
     * entries, the plain start index would point at a different station (the "previous station plays" symptom).
     */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val wanted = mediaItems.getOrNull(startIndex)?.mediaId
        DebugLog.i("Library", "ЗАПРОС воспроизведения: ${host.nameOf(wanted)} · список ${mediaItems.size} · индекс $startIndex · от ${controller.packageName}")
        host.resetStationState(wanted)
        val resolved = resolve(mediaItems)
        val pick = PlayRequest.pick(wanted, resolved.map { it.mediaId }, startIndex)
        val idx = pick.index
        when (pick.fix) {
            PlayRequest.Fix.MISSING -> DebugLog.e("Library", "выбранной станции $wanted нет в подготовленном списке — запуск невозможен, беру первую")
            PlayRequest.Fix.SHIFTED -> DebugLog.w("Library", "индекс исправлен $startIndex → $idx (список был сдвинут)")
            PlayRequest.Fix.NONE -> Unit
        }
        DebugLog.i("Library", "будет играть: ${host.nameOf(resolved.getOrNull(idx)?.mediaId)} → ${resolved.getOrNull(idx)?.localConfiguration?.uri}")
        // Guard: if the request arrived but the player did not switch, apply the same list to the player directly.
        if (wanted != null && resolved.isNotEmpty()) {
            val token = ++setToken
            val items = resolved.toList()
            host.handler.postDelayed({
                if (token != setToken) return@postDelayed
                val player = host.player()
                val cur = player.currentMediaItem?.mediaId
                if (cur == wanted) {
                    DebugLog.i("Library", "переключение подтверждено: ${host.nameOf(cur)}")
                } else {
                    DebugLog.e(
                        "Library",
                        "ПЛЕЕР НЕ ПЕРЕКЛЮЧИЛСЯ на ${host.nameOf(wanted)}: играет ${host.nameOf(cur)} · состояние ${PlayerNames.state(player.playbackState)} · playWhenReady=${player.playWhenReady} · " +
                            "элементов ${player.mediaItemCount} · индекс ${player.currentMediaItemIndex} · команда смены списка доступна=${player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)} — ставлю список напрямую"
                    )
                    try {
                        player.setMediaItems(items, idx, C.TIME_UNSET)
                        player.prepare()
                        player.play()
                    } catch (t: Throwable) {
                        DebugLog.e("Library", "не удалось поставить станцию напрямую: ${host.nameOf(wanted)}", t)
                    }
                }
            }, 700L)
        }
        return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolved, idx, startPositionMs))
    }
}
