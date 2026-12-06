package app.smradio.skins

/** A header photo on the phone: the photo and the path of its downloaded small copy. */
data class LoadedPhoto(val photo: HeaderPhoto, val path: String)

/** Where the header photos come from (the app: Wikimedia Commons, kept on the phone). */
fun interface HeaderPhotoSource {
    suspend fun load(): List<LoadedPhoto>
}

/** Where the chosen header look is kept. */
interface HeaderSkinStore {
    var headerSkin: HeaderSkin
}
