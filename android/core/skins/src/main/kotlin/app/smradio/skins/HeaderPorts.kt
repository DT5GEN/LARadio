package app.smradio.skins

/** A header photo on the phone: the photo and the path of its downloaded small copy. */
data class LoadedPhoto(val photo: HeaderPhoto, val path: String)

/** Where the header photos come from (the app: Wikimedia Commons, kept on the phone). */
interface HeaderPhotoSource {
    /** Every photo known by now, without their pictures. */
    suspend fun known(): List<HeaderPhoto>

    /** Asks for the next few places and returns every photo known then; the [liked] ones are kept. */
    suspend fun refill(liked: Set<String>): List<HeaderPhoto>

    /** [photo] with its small copy on the phone; null when it cannot be had. */
    suspend fun small(photo: HeaderPhoto): LoadedPhoto?

    /** Those of [photos] whose small copy is on the phone already; the network is not asked. */
    suspend fun onPhone(photos: List<HeaderPhoto>): List<LoadedPhoto>

    /** The path of a big copy of [photo] for the full-screen view (D-155); null when it cannot be had. */
    suspend fun large(photo: HeaderPhoto): String?

    /** Whether the small copy is still on the phone: the system may have deleted it. */
    fun isHere(photo: LoadedPhoto): Boolean
}

/** Where the short videos of an open photo come from (the app: Wikimedia Commons). */
interface HeaderVideoSource {
    /** The videos known without asking the network. */
    fun saved(): List<HeaderVideo>

    /** Every video there is, asked for when needed. */
    suspend fun known(): List<HeaderVideo>

    /** Whether a video may be loaded now: not over a network that counts megabytes. */
    fun allowed(): Boolean
}

/** Where the chosen header look and the liked photos are kept. */
interface HeaderSkinStore {
    var headerSkin: HeaderSkin
    /** titles of the photos the listener liked in the big view (D-155) */
    var likedPhotos: Set<String>
    /** the photos shown now and those shown before them */
    var photoTurn: PhotoTurn?
}
