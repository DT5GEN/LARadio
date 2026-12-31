package app.smradio.clip

import java.util.Random
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The parts of a car that are drawn one over another; [SNOW] comes in steps. An own car brings its [SHADOW] and the [SAND] before its wheels: they go where it goes. */
enum class CarPart { SHADOW, WHEELS, BODY, SNOW, SAND }

/**
 * A ready car: a picture of [wide] × [high] points, all places in it are counted in them. The picture of its snow has
 * [STEPS] pieces one under another, each [snowHigh] high, that lie on the car from [snowTop] on.
 */
enum class ClipCar(
    override val wide: Int, override val high: Int, val snowTop: Int, val snowHigh: Int,
    override val lamps: List<Pair<Float, Float>>,
    override val stands: List<Stand> = emptyList(),
    override val under: List<Pair<Float, Float>> = emptyList(),
    override val tyres: List<Tyre> = emptyList(),
) : CarShape {
    DRIFT(1029, 360, 17, 135, listOf(545f to 239f, 732f to 214f, 860f to 180f, 968f to 172f)),
    ROOX(
        995, 633, -7, 266, listOf(671f to 328f, 941f to 312f),
        listOf(Stand(73f, 535f, 46f), Stand(563f, 628f, 74f)),
        listOf(17f to 526f, 83f to 542f, 333f to 592f, 493f to 636f, 573f to 644f, 673f to 636f, 985f to 574f, 1003f to 552f, 873f to 526f, 453f to 526f),
        listOf(Tyre(73f, 449f, 50f, 82f), Tyre(562f, 527f, 78f, 101f)),
    ),
    DELICA(
        865, 703, -16, 431, listOf(51f to 399f, 307f to 404f),
        listOf(Stand(404f, 696f, 60f), Stand(818f, 612f, 36f), Stand(65f, 654f, 40f)),
        listOf(11f to 630f, 37f to 658f, 195f to 672f, 335f to 696f, 407f to 712f, 475f to 702f, 675f to 654f, 827f to 622f, 875f to 596f, 785f to 564f, 335f to 610f),
        listOf(Tyre(404f, 607f, 63f, 88f), Tyre(818f, 538f, 37f, 72f), Tyre(95f, 645f, 52f, 22f)),
    );

    class Stand(val x: Float, val y: Float, val half: Float)
    class Tyre(val x: Float, val y: Float, val halfWide: Float, val halfHigh: Float)

    companion object { const val STEPS = 4 }
}

/** Where a car and the smaller player before it stand in one look, in the units of [ClipScene]. [middle]: of the car; [ground]: the line of its wheels; [boxLeft], [boxBase]: of the player itself. */
class CarPlace private constructor(val car: CarShape, val width: Float, middle: Float, val ground: Float, val boxScale: Float, val boxLeft: Float, val boxBase: Float, /** null: it is a ready one */ val mine: MyCar? = null) {
    /** units in a point of the picture */
    val unit: Float = width / car.wide
    val left: Float = middle - width / 2
    /** the lower wheel of an own car is on the ground, whatever hangs under it */
    val top: Float = ground - (if (mine == null) car.high.toFloat() else car.stands.maxOf { it.y }) * unit
    /** where its snow begins, from [top] */
    val snowTop: Float get() = (car as? ClipCar)?.let { it.snowTop * unit } ?: 0f
    fun x(point: Float): Float = left + point * unit
    fun y(point: Float): Float = top + point * unit

    private class Puff(val at: Float, val pace: Float, val side: Float, val far: Float)
    private val dust: List<Puff> = if (car != ClipCar.DRIFT) emptyList() else Random(4).let { r -> List(46) { Puff(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()) } }

    /** [nod]: the bass, calmed down: the body is heavy. */
    fun at(t: Float, bass: Float, nod: Float): List<Sprite> = if (mine != null) listOf(CarPart.SHADOW, CarPart.BODY, CarPart.SAND).map { Sprite.Car(it, left, top) } else buildList {
        val aside = if (car == ClipCar.DRIFT) 2.4f * sin(t * PI.toFloat() / 2) else 0f
        val down = if (car.tyres.isEmpty()) 0f else DIP * unit * nod
        if (car.tyres.isNotEmpty()) add(Sprite.Car(CarPart.WHEELS, left, top))
        add(Sprite.Car(CarPart.BODY, left + aside, top + down))
        val snow = (t / SNOW_SECONDS).coerceIn(0f, 1f) * ClipCar.STEPS
        val whole = floor(snow).toInt()
        if (whole > 0) add(Sprite.Car(CarPart.SNOW, left + aside, top + down, whole))
        if (snow > whole) add(Sprite.Car(CarPart.SNOW, left + aside, top + down, whole + 1, snow - whole))
        val size = width / 101
        for ((x, y) in car.lamps) {
            val k = (1.7f + 1.5f * bass) / 2.6f * size
            add(Sprite.Piece(Bit.GLOW, x(x) + aside, y(y) + down, k, k, shown = 0.3f + 0.6f * bass, color = LIGHT, adds = true))
        }
        for (p in dust) {
            val q = (p.at + t * (0.5f + 0.4f * p.pace)).mod(1f)
            val x = if (p.side < 0.68f) 7.5f - q * 18 * (0.4f + p.far) else 96.5f + q * 11 * (0.3f + p.far)
            val y = 1 + q * (1 - q * 0.55f) * 26 * p.far + 2 * p.pace
            val k = (1 + 3.6f * q) * (0.5f + 0.6f * p.side) * size
            add(Sprite.Piece(Bit.SPOT, left + aside + x * size, ground - y * size, k, k, shown = 0.62f * (1 - q).pow(1.3f) * min(1f, q / 0.05f), color = DUST))
        }
    }

    companion object {
        /** how far the body goes down, in points of the picture */
        private const val DIP = 5f
        /** until so late in the video the snow on the roof grows */
        const val SNOW_SECONDS = 6.5f
        private const val LIGHT = 0xFFF3C4
        private const val DUST = 0xF2F7FF

        /**
         * An own car stands where the ready one of the pier does, so it stays when the look behind it is another one. A high
         * one is smaller: it does not reach the frame, which is [above] it. At most a third of it is beyond the edge.
         */
        fun of(mine: MyCar, look: ClipLook, above: Float): CarPlace {
            val usual = of(ClipCar.ROOX, look)
            val shape = mine.shape()
            val width = fit(usual, shape, above).let { (fit, most) -> (fit * mine.size).coerceAtMost(most) }
            val middle = (usual.left + usual.width / 2 + mine.aside).coerceIn(width / 6, ClipScene.WIDTH - width / 6)
            return CarPlace(shape, width, middle, usual.ground, usual.boxScale, usual.boxLeft, usual.boxBase, mine)
        }

        /** How far it is moved when a finger wants [aside]: not further than it goes. */
        fun moved(mine: MyCar, aside: Float, look: ClipLook, above: Float): MyCar {
            val p = of(mine.copy(aside = aside), look, above)
            val usual = of(ClipCar.ROOX, look)
            return mine.copy(aside = p.left + p.width / 2 - usual.left - usual.width / 2)
        }

        /** How big it can be made here. */
        fun sizes(mine: MyCar, look: ClipLook, above: Float): ClosedFloatingPointRange<Float> =
            fit(of(ClipCar.ROOX, look), mine.shape(), above).let { (fit, most) -> MyCar.SIZES.start..(most / fit).coerceIn(1f, MyCar.SIZES.endInclusive) }

        /** how wide it is when nobody has changed it, and at most */
        private fun fit(usual: CarPlace, shape: CarShape, above: Float): Pair<Float, Float> {
            val most = (usual.ground - above) / shape.stands.maxOf { it.y } * shape.wide
            return min(usual.width, most) to most
        }

        fun of(car: ClipCar, look: ClipLook): CarPlace {
            fun p(width: Float, middle: Float, ground: Float, scale: Float, left: Float, base: Float) = CarPlace(car, width, middle, ground, scale, left, base)
            return when (look) {
                ClipLook.COVER -> when (car) { ClipCar.DRIFT -> p(101f, 55f, 148f, 0.62f, 5f, 171.8f); ClipCar.ROOX -> p(70f, 68.5f, 159f, 0.62f, 5f, 158.8f); ClipCar.DELICA -> p(64f, 72.5f, 158.5f, 0.62f, 5f, 158.8f) }
                ClipLook.TALL -> when (car) { ClipCar.DRIFT -> p(92f, 55f, 176.5f, 0.44f, 2.5f, 190f); ClipCar.ROOX -> p(62f, 72f, 187.5f, 0.6f, 3.5f, 187.5f); ClipCar.DELICA -> p(50f, 74f, 187.5f, 0.6f, 6f, 187.5f) }
                ClipLook.WIDE -> when (car) { ClipCar.DRIFT -> p(101f, 54f, 159f, 0.62f, 4f, 186f); ClipCar.ROOX -> p(76f, 67f, 178f, 0.68f, 3f, 178f); ClipCar.DELICA -> p(64f, 70f, 180f, 0.68f, 4f, 180f) }
            }
        }
    }
}
