package app.smradio.ui

import kotlinx.coroutines.flow.drop
import app.smradio.skins.LOS_ANGELES
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.debug.DebugLog
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderPhotoSource
import app.smradio.skins.HeaderSkin
import app.smradio.skins.CommonsVideos
import app.smradio.skins.HeaderSkinStore
import app.smradio.skins.HeaderVideo
import app.smradio.skins.HeaderVideoSource
import app.smradio.skins.LaVideos
import app.smradio.skins.LoadedPhoto
import app.smradio.skins.PhotoTurn
import app.smradio.skins.PhotoTurns
import app.smradio.skins.VideoClip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Random

/** A header photo opened big (D-155): the small copy at once, [largePath] when the big one has arrived, [video] of the place if it has one. */
data class PhotoView(val photo: LoadedPhoto, val largePath: String? = null, val video: HeaderVideo? = null)

/**
 * [shown]: the photos in the header now; [credits]: every photo found, for the settings (their licenses ask for it);
 * [viewing]: the photo held open big; [liked]: titles of the liked photos.
 */
data class HeaderSkinUi(
    val skin: HeaderSkin = HeaderSkin.OFF,
    val shown: List<LoadedPhoto> = emptyList(),
    val credits: List<HeaderPhoto> = emptyList(),
    val loading: Boolean = false,
    val viewing: PhotoView? = null,
    val liked: Set<String> = emptySet(),
    /** the photos are of the country listened to, not of Los Angeles whatever sounds */
    val follow: Boolean = true,
)

/**
 * The header look (docs/PROGRESS.md D-151): photos are loaded only once a look with photos is chosen, others every hour
 * out of a few hundred (D-168). The list of photos grows a few places at a time while the header is seen.
 */
class HeaderSkinViewModel(
    private val store: HeaderSkinStore,
    private val source: HeaderPhotoSource,
    private val videoSource: HeaderVideoSource,
    /** the country the photos are wanted of (D-227) */
    private val country: StateFlow<String> = MutableStateFlow(LOS_ANGELES),
    follow: Boolean = true,
    private val onFollow: (Boolean) -> Unit = {},
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val hour: () -> Int = { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) },
    private val random: Random = Random(),
) : ViewModel() {
    private val _state = MutableStateFlow(HeaderSkinUi(store.headerSkin, liked = store.likedPhotos, follow = follow))
    val state: StateFlow<HeaderSkinUi> = _state.asStateFlow()

    /** every photo known */
    private var pool: List<HeaderPhoto> = emptyList()
    /** those of the current turn that are on the phone */
    private var loaded: List<LoadedPhoto> = emptyList()
    /** some of the photos of this turn did not load, others from the phone are in their places */
    private var standIns = false
    private var loading: Job? = null
    private var triedAt: Long? = null
    /** the country whose photos were asked for last */
    private var triedCountry: String? = null
    private var refilledAt: Long? = null
    private var bigCopy: Job? = null
    private var video: Job? = null
    private var videos: List<HeaderVideo> = emptyList()
    private var lastClip: VideoClip? = null

    init {
        rotate()
        viewModelScope.launch {
            country.drop(1).collect {
                // what loads now is of the country before
                loading?.cancel()
                rotate()
            }
        }
    }

    fun setSkin(skin: HeaderSkin) {
        store.headerSkin = skin
        _state.update { it.copy(skin = skin) }
        DebugLog.i("Skin", "шапка: ${skin.name}")
        // the other look wants another number of photos
        loading?.cancel()
        triedAt = null
        rotate()
    }

    /** The photos of the country listened to, or of Los Angeles always; [country] answers with the one to show. */
    fun setFollow(on: Boolean) {
        _state.update { it.copy(follow = on) }
        onFollow(on)
    }

    /**
     * The photos for this moment: others every [PERIOD_MS]. Those the system has deleted are left out and asked for
     * again (D-167), like photos that did not load before, but not more often than every [RETRY_MS].
     */
    fun rotate() {
        val skin = _state.value.skin
        if (skin == HeaderSkin.OFF) {
            _state.update { it.copy(shown = emptyList(), loading = false) }
            return
        }
        val count = countFor(skin)
        val here = loaded.filter(source::isHere)
        _state.update { it.copy(shown = here.take(count)) }
        if (loading?.isActive == true) return
        val wanted = country.value
        val move = wanted != store.shownCountry
        val stale = isOver(store.photoTurn, count) || here.size < count || standIns
        val change = (stale || move) && (passed(triedAt, RETRY_MS) || triedCountry != wanted)
        val refill = passed(refilledAt, REFILL_MS)
        if (!change && !refill) return
        if (change && here.size < loaded.size) DebugLog.i("Skin", "фото удалены с телефона: ${loaded.size - here.size}, загружаю снова")
        loading = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            if (change) {
                triedAt = clock()
                triedCountry = wanted
                // until the photos of another country are here, those shown before stay, and change every hour as ever
                if (!(move && moveTo(wanted, count)) && stale) show(count)
            }
            if (refill && pool.isNotEmpty()) {
                refilledAt = clock()
                io("список фото") { source.refill(store.likedPhotos, store.shownCountry) }?.let { pool = it }
                showCredits()
            }
            _state.update { it.copy(loading = false) }
        }
    }

    private fun passed(since: Long?, ms: Long) = since == null || clock() - since !in 0 until ms

    private fun isOver(turn: PhotoTurn?, count: Int): Boolean =
        turn == null || turn.isOver(clock(), PERIOD_MS) || turn.titles.size < minOf(count, pool.size)

    /** Shows the photos of the current turn or, when it is over, of the next one; without the network the old ones stay. */
    private suspend fun show(count: Int) {
        if (pool.isEmpty()) pool = io("список фото") { source.known(store.shownCountry) }.orEmpty()
        if (pool.isEmpty()) return
        val saved = store.photoTurn
        val turn = if (saved != null && !isOver(saved, count) && find(saved).size == saved.titles.size) saved
        else PhotoTurns.next(pool, count, saved, clock(), PhotoTurns.isEvening(hour()), store.likedPhotos, random)
        // a dead network takes most of a minute per photo: meanwhile the header shows what the phone has
        if (loaded.filter(source::isHere).size < count) showFrom(find(turn), count)
        var photos = download(find(turn))
        if (photos.isNotEmpty()) {
            if (turn != saved) {
                store.photoTurn = turn
                DebugLog.i("Skin", "новые фото: ${photos.joinToString { it.photo.caption }}; показано ${turn.seen.size} из ${pool.size}")
            }
        } else if (loaded.isEmpty() && saved != null) {
            // started without the network after the hour was over: the photos of last time are on the phone
            photos = download(find(saved))
        }
        standIns = photos.size < minOf(count, pool.size)
        if (standIns) {
            // those shown now stay before others are taken
            val kept = (photos + loaded.filter(source::isHere)).distinctBy { it.photo.title }.take(count)
            showFrom(kept.map { it.photo }, count, kept)
            DebugLog.i("Skin", "новых фото загрузилось ${photos.size} из $count, показаны разные с телефона: ${loaded.size}")
        } else {
            loaded = photos
            _state.update { it.copy(shown = loaded.filter(source::isHere).take(count)) }
        }
        if (videos.isEmpty()) videos = io("список видео") { videoSource.saved() }.orEmpty()
        showCredits()
    }

    /** Shows the photos of [to] once all of them are on the phone; false: they are not, nothing has changed. */
    private suspend fun moveTo(to: String, count: Int): Boolean {
        val list = io("список фото «$to»") { source.known(to) }.orEmpty()
        if (list.size < count) { DebugLog.i("Skin", "фото страны «$to»: в списке ${list.size}, остаются прежние"); return false }
        val turn = PhotoTurns.next(list, count, null, clock(), PhotoTurns.isEvening(hour()), store.likedPhotos, random)
        val byTitle = list.associateBy { it.title }
        val photos = download(turn.titles.mapNotNull(byTitle::get))
        if (photos.size < count) { DebugLog.i("Skin", "фото страны «$to»: загрузилось ${photos.size} из $count, остаются прежние"); return false }
        val from = store.shownCountry
        pool = list
        loaded = photos
        standIns = false
        refilledAt = null
        store.shownCountry = to
        // the round of this country goes on where it was
        val last = store.photoTurn
        store.photoTurn = turn.copy(number = (last?.number ?: 0) + 1, seen = last?.seen.orEmpty() + turn.seen)
        DebugLog.i("Skin", "фото страны $from → $to: ${photos.joinToString { it.photo.caption }}")
        _state.update { it.copy(shown = photos) }
        showCredits()
        return true
    }

    /** Shows [wanted] as far as they are on the phone, and different other photos of the phone in the free places. */
    private suspend fun showFrom(wanted: List<HeaderPhoto>, count: Int, known: List<LoadedPhoto> = emptyList()) {
        val here = (known + io("фото на телефоне") { source.onPhone((wanted + pool).distinctBy { it.title }) }.orEmpty()).associateBy { it.photo.title }
        val first = wanted.filter { it.title in here }
        val chosen = PhotoTurns.fill(first, here.values.map { it.photo }, count, PhotoTurns.isEvening(hour()), random)
        if (chosen.isEmpty()) return
        loaded = chosen.mapNotNull { here[it.title] }
        _state.update { it.copy(shown = loaded.take(count)) }
    }

    /** The photos of [turn]; one shown now may have left the list since. */
    private fun find(turn: PhotoTurn): List<HeaderPhoto> {
        val known = (loaded.map { it.photo } + pool).associateBy { it.title }
        return turn.titles.mapNotNull(known::get)
    }

    private suspend fun download(photos: List<HeaderPhoto>): List<LoadedPhoto> =
        photos.mapNotNull { p -> io("фото «${p.caption}»") { source.small(p) } }

    private fun showCredits() = _state.update { it.copy(credits = (pool + loaded.map { p -> p.photo } + CommonsVideos.credits(videos)).distinctBy { p -> p.title }) }

    /** [block] off the main thread; null when it fails. */
    private suspend fun <T> io(what: String, block: suspend () -> T): T? = try {
        withContext(io) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        DebugLog.w("Skin", "$what: не загрузилось: ${e.message}")
        null
    }

    /** A photo held in the header opens big (D-155): the small copy at once, the big one when it arrives. */
    fun open(photo: LoadedPhoto) {
        DebugLog.i("Skin", "фото крупно: ${photo.photo.caption}")
        _state.update { it.copy(viewing = PhotoView(photo)) }
        bigCopy?.cancel()
        bigCopy = viewModelScope.launch {
            val path = io("крупное фото") { source.large(photo.photo) }
            val nothing = path == null && !source.isHere(photo)
            if (nothing) DebugLog.w("Skin", "фото «${photo.photo.caption}» нет на телефоне, закрываю")
            _state.update { s -> if (s.viewing?.photo == photo) s.copy(viewing = if (nothing) null else s.viewing.copy(largePath = path)) else s }
            if (nothing) rotate()
        }
        video?.cancel()
        video = viewModelScope.launch { findVideo(photo) }
    }

    /** The open photo of some places comes alive (D-176); without a video it stays a photo with its slow move. */
    private suspend fun findVideo(photo: LoadedPhoto) {
        val place = photo.photo.caption
        if (!LaVideos.has(place)) return DebugLog.i("Skin", "видео места «$place»: нет")
        if (!videoSource.allowed()) return DebugLog.i("Skin", "видео места «$place»: сеть лимитная или её нет, остаётся фото")
        videos = io("список видео") { videoSource.known() } ?: return
        showCredits()
        val found = CommonsVideos.pick(videos, place, lastClip, random) ?: return DebugLog.w("Skin", "видео места «$place»: найдено 0")
        lastClip = found.clip
        DebugLog.i("Skin", "видео места «$place»: ${found.clip.caption}")
        _state.update { s -> if (s.viewing?.photo == photo) s.copy(viewing = s.viewing.copy(video = found)) else s }
    }

    fun close() {
        bigCopy?.cancel()
        video?.cancel()
        _state.update { it.copy(viewing = null) }
    }

    /** ♥ on the open photo, for fun; kept between launches. */
    fun toggleLike() {
        val title = _state.value.viewing?.photo?.photo?.title ?: return
        val liked = _state.value.liked.let { if (title in it) it - title else it + title }
        store.likedPhotos = liked
        _state.update { it.copy(liked = liked) }
    }

    companion object {
        const val PERIOD_MS = 60 * 60 * 1000L
        const val RETRY_MS = 5 * 60 * 1000L
        /** between requests for the next few places */
        const val REFILL_MS = 9 * 60 * 1000L

        fun countFor(skin: HeaderSkin): Int = if (skin == HeaderSkin.COLLAGE) 4 else 3

        fun factory(container: app.smradio.AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val header = container.header
                HeaderSkinViewModel(container.displayPrefs, header.photos, header.videos, header.country.current, header.country.follow, { header.country.follow = it })
            }
        }
    }
}
