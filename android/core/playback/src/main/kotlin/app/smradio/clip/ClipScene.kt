package app.smradio.clip

import kotlin.math.roundToInt

/** What the video looks like: the song alone, or a frame around a video, upright or lying. */
enum class ClipLook { COVER, TALL, WIDE }

/** What is drawn, from the back to the front. The pictures that stand still are drawn once, only the rest is anew (D-243). */
sealed interface Sprite {
    /** a picture as big as the whole frame */
    data class Still(val what: Layer) : Sprite
    /** the video in its window */
    data class Video(val window: Area) : Sprite
    data class Wheel(val x: Float, val y: Float, val scale: Float, val degrees: Float) : Sprite
    /** a ring of a speaker, [x], [y]: its middle; [scale] with the size of the player on the sand */
    data class Cone(val index: Int, val x: Float, val y: Float, val scale: Float) : Sprite
    /** a small bar of the player on the sand, round at its ends */
    data class Stick(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float, /** null: as the player shines */ val color: Int? = null) : Sprite
    /** a part of the car, [x], [y]: the left top corner of its picture; [step]: how much snow */
    data class Car(val part: CarPart, val x: Float, val y: Float, val step: Int = 0, val shown: Float = 1f) : Sprite
    /** a part of the picture where all big bars are lit */
    data class Lit(val area: Area) : Sprite
    /** a small picture around its own middle: made wider and higher, then turned; [color]: what its white becomes; [adds]: it shines */
    data class Piece(val bit: Bit, val x: Float, val y: Float, val wide: Float = 1f, val high: Float = wide, val degrees: Float = 0f, val kind: Int = 0, val shown: Float = 1f, val color: Int = 0xFFFFFF, val adds: Boolean = false) : Sprite
    /** the lower part of the video is darker, so that the words over it are read; [shown]: 0..1 */
    data class Shade(val area: Area, val shown: Float) : Sprite
    /** the lines of the song */
    data class Words(val area: Area, val card: SungLines.Card, val shown: Float) : Sprite
}

enum class Layer { BACK, BODY, /** the player by itself, where a car stands behind it */ PLAYER, FRONT, /** those of the screen, where something moves before the front */ LINES }

/** Where everything stands, in units of a tenth of the width of a 1080 × 1920 video less one: 108 × 192. */
class ClipScene(val look: ClipLook, /** the name, the artist and the frequency are shown */ val song: Boolean = true, /** there is room for the lines of the song */ val words: Boolean = false, val theme: ClipTheme = ClipTheme.SUNSET, /** the listener's own car, in a look without one */ val mine: MyCar? = null) {
    /** the line between the sky and the sea */
    val horizon: Float = if (look == ClipLook.COVER) 123.5f else 46f
    val sunShift: Float = when (look) { ClipLook.COVER -> 0f; ClipLook.TALL -> 24f; ClipLook.WIDE -> 6f }
    private val wheelX = when (look) { ClipLook.COVER -> WHEEL_X; ClipLook.TALL -> 15f; ClipLook.WIDE -> 30f }
    private val wheelY = when (look) { ClipLook.COVER -> WHEEL_Y + 66; ClipLook.TALL -> 33f; ClipLook.WIDE -> 31f }
    private val wheelScale = if (look == ClipLook.TALL) 0.92f else 1f
    /** the player on the sand: its left top corner and its size */
    val boxScale: Float
    val boxX: Float
    val boxY: Float
    /** the sand is made for the big player; beside a car it lies where it always does */
    val sandScale: Float = if (look == ClipLook.WIDE) 1.15f else 1f
    val sandX: Float = 54 - 54 * sandScale
    val sandY: Float = when (look) { ClipLook.COVER -> 66f; ClipLook.TALL -> 109.5f; ClipLook.WIDE -> 79f }
    /** null: there is no car */
    val place: CarPlace?

    /** the lit frame around the video and the words under it */
    val frame: Area? = when (look) {
        ClipLook.COVER -> null
        ClipLook.TALL -> Area(19f, 16f, 89f, 130f + cap())
        ClipLook.WIDE -> Area(5f, 48f - up(), 103f, 104f + cap())
    }
    /** the hole in it */
    val window: Area? = when (look) {
        ClipLook.COVER -> null
        ClipLook.TALL -> Area(22f, 19f, 86f, 130f)
        ClipLook.WIDE -> Area(8f, 51f - up(), 100f, 104f - up())
    }
    /** the lit screen with the name of the song, where there is no video */
    val panel: Area? = if (look == ClipLook.COVER) Area(9f, 31f - up(), 99f, 78f + down()) else null
    /** where the roof of an own car may reach */
    val above: Float = (frame ?: panel!!).bottom + 1.5f

    init {
        place = mine?.let { CarPlace.of(it, look, above) } ?: theme.car?.let { CarPlace.of(it, look) }
        boxScale = place?.boxScale ?: sandScale
        boxX = if (place == null) sandX else place.boxLeft - BOX_LEFT * boxScale
        boxY = if (place == null) sandY else place.boxBase - BOX_BASE * boxScale
    }

    /** the name of the radio over it: the size of its letters and the line they stand on */
    val brandSize: Float = if (look == ClipLook.COVER) 8.2f else 6f
    val brandBase: Float = if (look != ClipLook.COVER) 10.5f else if (words) 15.5f else 23f
    /** where it is */
    val brand: Area get() = Area(54 - brandSize * 5.5f, brandBase - brandSize * 0.9f, 54 + brandSize * 5.5f, brandBase + brandSize * 0.3f)
    /** how much lower than [PANEL_BARS] the big bars stand */
    val barsDown: Float = down()
    /** where the lines of the song are; null: there are none */
    val lines: Area? = if (!words) null else when (look) {
        ClipLook.COVER -> Area(13f, 40.5f, 95f, 58.5f)
        ClipLook.TALL -> Area(24.5f, 107f, 83.5f, 128f)
        ClipLook.WIDE -> Area(9f, 88.5f, 99f, 105.5f)
    }
    private val shade: Area? = if (words && look == ClipLook.TALL) Area(22f, 98f, 86f, 130f) else null

    /** the lit frame grows for the words: up, and on the panel a little down */
    private fun up() = if (!words) 0f else when (look) { ClipLook.COVER -> 10f; ClipLook.TALL -> 0f; ClipLook.WIDE -> 17f }
    private fun down() = if (words && look == ClipLook.COVER) 6f else 0f

    internal val feast: ClipFeast? = if (theme.festive) ClipFeast(this) else null
    // what stands in the look of a feast, for the one who draws it
    val sky: List<Put> get() = feast?.sky.orEmpty()
    val ground: List<Put> get() = feast?.ground.orEmpty()
    val before: List<Put> get() = feast?.front.orEmpty()
    val ledge: Put? get() = feast?.ledge
    val garlands: List<Garland> get() = feast?.garlands.orEmpty()

    private fun cap() = if (song) 13f else 3f

    fun wheel(seconds: Float) = Sprite.Wheel(wheelX, wheelY, wheelScale, seconds * DEGREES_A_SECOND % 360)

    /** Everything at [seconds]; [bars]: 0..1 each, [bass]: 0..1; [sung]: the lines of the song; [nod], [late]: see [SoundMotion.nod], now and a moment ago. */
    fun at(seconds: Float, bars: FloatArray, bass: Float, sung: List<SungLines.Seen> = emptyList(), nod: Float = bass, late: Float = nod): List<Sprite> = buildList {
        add(Sprite.Still(Layer.BACK))
        feast?.let { addAll(it.far(seconds)) }
        add(wheel(seconds))
        feast?.let { addAll(it.beams(seconds)) }
        window?.let { add(Sprite.Video(it)) }
        val words = lines?.let { a -> sung.map { Sprite.Words(a, it.card, it.shown) } }.orEmpty()
        // over the video, but not over its frame
        if (shade != null && words.isNotEmpty()) { add(Sprite.Shade(shade, sung.sumOf { it.shown.toDouble() }.toFloat().coerceAtMost(1f))); addAll(words) }
        add(Sprite.Still(Layer.BODY))
        if (place != null) {
            // what shines is behind the car, only what falls is before it
            feast?.let { addAll(it.shine(seconds, bass)) }
            addAll(place.at(seconds, bass, nod))
            add(Sprite.Still(Layer.PLAYER))
        }
        for ((i, c) in CONES.withIndex()) {
            // the middle goes further than the rings
            val inner = 1 - c.part
            add(Sprite.Cone(i, boxX + c.x * boxScale, boxY + (c.y - bass * 0.25f * inner) * boxScale, boxScale * (1 + bass * (0.05f + 0.24f * inner))))
        }
        for ((i, level) in SoundMotion.mini(bars).withIndex()) {
            val (x, y) = STICKS[i]
            val high = STICK_LOW + (STICK_HIGH - STICK_LOW) * level
            add(Sprite.Stick(boxX + x * boxScale, boxY + y * boxScale, boxX + (x - high * 0.015f) * boxScale, boxY + (y - high) * boxScale, STICK_WIDTH * boxScale))
        }
        // what decorates the player lies on its speakers
        if (feast != null || place != null) add(Sprite.Still(Layer.FRONT))
        if (look == ClipLook.COVER) for (i in bars.indices) {
            val lit = (bars[i] * SEGMENTS).roundToInt()
            if (lit > 0) add(Sprite.Lit(bar(i, lit)))
        }
        if (shade == null) addAll(words)
        if (feast == null && place == null) return@buildList Unit.also { add(Sprite.Still(Layer.FRONT)) }
        if (feast != null && place == null) { addAll(feast.shine(seconds, bass)); addAll(feast.guest(seconds, nod, late)) }
        feast?.let { addAll(it.fall(seconds)) }
        add(Sprite.Still(Layer.LINES))
    }

    /** the lowest [lit] pieces of the big bar [i] */
    fun bar(i: Int, lit: Int): Area {
        val step = PANEL_BARS.width / SoundMotion.BARS
        val left = PANEL_BARS.left + i * step
        val bottom = PANEL_BARS.bottom + barsDown
        return Area(left, bottom - 1 - (lit - 1) * 1.5f, left + step * 0.8f, bottom)
    }

    /** Is the player on the sand under the finger. */
    fun onPlayer(x: Float, y: Float): Boolean = x in boxX + 26 * boxScale..boxX + 80 * boxScale && y in boxY + 34 * boxScale..boxY + 84 * boxScale

    /** What is pressed to film: the player, or more of what is around it, so that it is [least] units wide at least. */
    fun button(least: Float): Area {
        val side = maxOf(56 * boxScale, least)
        val left = (boxX + 54 * boxScale - side / 2).coerceIn(0f, WIDTH - side)
        val top = (boxY + 54 * boxScale - side / 2).coerceAtMost(HEIGHT - side)
        return Area(left, top, left + side, top + side)
    }

    /** [x], [y]: the middle; [part]: how wide it is against the rim, which stands still. */
    class Ring(val x: Float, val y: Float, val part: Float)

    companion object {
        const val WIDTH = 108f
        const val HEIGHT = 192f
        const val WHEEL_X = 44.5f
        const val WHEEL_Y = 38.5f
        const val DEGREES_A_SECOND = 7f
        /** the left edge and the foot of the player in its own drawing */
        private const val BOX_LEFT = 29f
        private const val BOX_BASE = 79.5f

        const val SEGMENTS = 9
        /** where the big bars stand on the panel of the song */
        val PANEL_BARS = Area(14f, 54f, 94f, 67f)

        /** the rings of the left speaker and of the right one, as in the pictures "cone0".."cone5" */
        val CONES = listOf(
            Ring(42.66f, 70.39f, 0.856f), Ring(42.75f, 70.41f, 0.577f), Ring(42.8f, 70.41f, 0.309f),
            Ring(69.04f, 67.47f, 0.855f), Ring(69.1f, 67.49f, 0.577f), Ring(69.13f, 67.5f, 0.31f),
        )
        private val STICKS = listOf(38.48f to 61.35f, 40.49f to 61.2f, 42.46f to 61.06f, 44.4f to 60.93f, 46.31f to 60.79f)
        private const val STICK_LOW = 0.2f
        private const val STICK_HIGH = 3.3f
        private const val STICK_WIDTH = 1.7f
    }
}
