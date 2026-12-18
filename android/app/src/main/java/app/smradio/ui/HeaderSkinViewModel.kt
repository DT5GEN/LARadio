package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.debug.DebugLog
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderPhotoSource
import app.smradio.skins.HeaderSkin
import app.smradio.skins.HeaderSkinStore
import app.smradio.skins.LoadedPhoto
import app.smradio.skins.PhotoRotation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A header photo opened big (D-155): the small copy at once, [largePath] when the big one has arrived. */
data class PhotoView(val photo: LoadedPhoto, val largePath: String? = null)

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
)

/** The header look (docs/PROGRESS.md D-151): photos are loaded only once a look with photos is chosen. */
class HeaderSkinViewModel(
    private val store: HeaderSkinStore,
    private val source: HeaderPhotoSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _state = MutableStateFlow(HeaderSkinUi(store.headerSkin, liked = store.likedPhotos))
    val state: StateFlow<HeaderSkinUi> = _state.asStateFlow()

    private var photos: List<LoadedPhoto> = emptyList()
    private var loading: Job? = null
    private var loadedAt = 0L
    private var bigCopy: Job? = null

    init {
        if (store.headerSkin != HeaderSkin.OFF) load()
    }

    fun setSkin(skin: HeaderSkin) {
        store.headerSkin = skin
        _state.update { it.copy(skin = skin) }
        DebugLog.i("Skin", "шапка: ${skin.name}")
        if (skin != HeaderSkin.OFF && photos.isEmpty()) load() else rotate()
    }

    /**
     * The photos for this moment: the next few every [PERIOD_MS]. Those the system has deleted are left out and asked
     * for again (D-167), like photos that did not load before.
     */
    fun rotate() {
        val skin = _state.value.skin
        if (skin == HeaderSkin.OFF) {
            _state.update { it.copy(shown = emptyList()) }
            return
        }
        val wanted = PhotoRotation.pick(photos, countFor(skin), clock(), PERIOD_MS)
        val shown = wanted.filter(source::isHere)
        _state.update { it.copy(shown = shown) }
        if (shown.isEmpty() || shown.size < wanted.size) reload(missing = wanted.size - shown.size)
    }

    /** Loads again, but not more often than every [RETRY_MS]: without the network each try fails. */
    private fun reload(missing: Int) {
        if (loading?.isActive == true || clock() - loadedAt in 0 until RETRY_MS) return
        DebugLog.i("Skin", if (missing > 0) "фото удалены с телефона: $missing, загружаю снова" else "фото ещё нет, загружаю снова")
        load()
    }

    /** A photo held in the header opens big (D-155): the small copy at once, the big one when it arrives. */
    fun open(photo: LoadedPhoto) {
        DebugLog.i("Skin", "фото крупно: ${photo.photo.caption}")
        _state.update { it.copy(viewing = PhotoView(photo)) }
        bigCopy?.cancel()
        bigCopy = viewModelScope.launch {
            val path = try {
                withContext(io) { source.large(photo.photo) }
            } catch (e: Exception) {
                DebugLog.w("Skin", "крупное фото не загрузилось: ${e.message}")
                null
            }
            val nothing = path == null && !source.isHere(photo)
            if (nothing) DebugLog.w("Skin", "фото «${photo.photo.caption}» нет на телефоне, закрываю")
            _state.update { s -> if (s.viewing?.photo == photo) s.copy(viewing = if (nothing) null else PhotoView(photo, path)) else s }
            if (nothing) rotate()
        }
    }

    fun close() {
        bigCopy?.cancel()
        _state.update { it.copy(viewing = null) }
    }

    /** ♥ on the open photo, for fun; kept between launches. */
    fun toggleLike() {
        val title = _state.value.viewing?.photo?.photo?.title ?: return
        val liked = _state.value.liked.let { if (title in it) it - title else it + title }
        store.likedPhotos = liked
        _state.update { it.copy(liked = liked) }
    }

    private fun load() {
        if (loading?.isActive == true) return
        loadedAt = clock()
        _state.update { it.copy(loading = true) }
        loading = viewModelScope.launch {
            photos = try {
                withContext(io) { source.load() }
            } catch (e: Exception) {
                DebugLog.w("Skin", "фото для шапки не загрузились: ${e.message}")
                photos
            }
            _state.update { it.copy(loading = false, credits = photos.map { p -> p.photo }) }
            rotate()
        }
    }

    companion object {
        const val PERIOD_MS = 3 * 60 * 60 * 1000L
        const val RETRY_MS = 5 * 60 * 1000L

        fun countFor(skin: HeaderSkin): Int = if (skin == HeaderSkin.COLLAGE) 4 else 3

        fun factory(container: app.smradio.AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { HeaderSkinViewModel(container.displayPrefs, container.headerPhotos) }
        }
    }
}
