package app.smradio.playback

/**
 * Where the parts of the player cover go (D-145), in the coordinates of the 512 × 512 picture. The system crops the
 * square to its middle band and draws its own title and buttons over it — differently on each phone maker's skin.
 * Measured on photos of the real players: Samsung One UI (title top left, the buttons in a row at the bottom) and
 * stock Android on a Pixel (title in the middle left, a big play button on the right, the other buttons below).
 */
data class ArtworkLayout(
    val barsLeft: Float, val barsTop: Float, val barsRight: Float, val barsBottom: Float,
    val digitsLeft: Float, val digitsRight: Float, val digitsBase: Float, val digitsMaxSize: Float,
    /** a dotted pixel frame around the button row (only where the row's place is known) */
    val buttonFrame: Boolean,
) {
    companion object {
        /** bars behind the title, the frequency between the output chip and the seek bar, the bottom left to the buttons */
        val SAMSUNG = ArtworkLayout(30f, 206f, 238f, 270f, 262f, 488f, 272f, 52f, buttonFrame = true)

        /** everything in the top band, above the title and left of the big play button */
        val STOCK = ArtworkLayout(60f, 180f, 226f, 222f, 236f, 410f, 222f, 44f, buttonFrame = false)

        fun of(manufacturer: String?): ArtworkLayout = if (manufacturer.equals("samsung", ignoreCase = true)) SAMSUNG else STOCK
    }
}
