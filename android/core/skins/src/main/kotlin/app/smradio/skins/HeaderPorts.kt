package app.smradio.skins

/** A header photo on the phone: the photo and the path of its downloaded small copy. */
data class LoadedPhoto(val photo: HeaderPhoto, val path: String)

/** Where the header photos come from (the app: Wikimedia Commons, kept on the phone). */
fun interface HeaderPhotoSource {
    suspend fun load(): List<LoadedPhoto>

    /** The path of a big copy of [photo] for the full-screen view (D-155); null when it cannot be had. */
    suspend fun large(photo: HeaderPhoto): String? = null

    /** Whether the small copy is still on the phone: the system may have deleted it. */
    fun isHere(photo: LoadedPhoto): Boolean = true
}

/** Where the chosen header look and the liked photos are kept. */
interface HeaderSkinStore {
    var headerSkin: HeaderSkin
    /** titles of the photos the listener liked in the big view (D-155) */
    var likedPhotos: Set<String>
}
