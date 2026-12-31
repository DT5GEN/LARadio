package app.smradio.clip

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.serialization.Serializable

/** What stands in a look of a video: a ready car or the listener's own. All places are points of its picture. */
interface CarShape {
    val wide: Int
    val high: Int
    /** the middles of its head lamps */
    val lamps: List<Pair<Float, Float>>
    /** where the wheels stand, and half of how wide they are there; empty: they are hidden by the snow they throw up */
    val stands: List<ClipCar.Stand>
    /** what is dark under the car, between the wheels */
    val under: List<Pair<Float, Float>>
    /** what stays where it is when the body goes down */
    val tyres: List<ClipCar.Tyre>
}

@Serializable
data class Spot(val x: Float, val y: Float)

/**
 * The listener's own car (D-263): a picture of [wide] × [high] points that is kept on the phone, and how it stands.
 * [feet]: where its wheels touch the ground, two or three places; [plate]: the corners of what covers its
 * number, from the left upper one around. Both are places in the picture as it is kept; the turn and the mirror come later.
 */
@Serializable
data class MyCar(
    val id: String, val wide: Int, val high: Int, val feet: List<Spot>,
    /** the look it stands in: one without a car */
    val ground: ClipTheme = ClipTheme.SUNSET,
    /** how far from its usual place, in the units of [ClipScene] */
    val aside: Float = 0f,
    val size: Float = 1f,
    /** degrees */
    val tilt: Float = 0f,
    val mirrored: Boolean = false,
    val plate: List<Spot>? = null,
) {
    /** The same picture; where it stands does not matter. */
    val drawing: MyCar get() = copy(aside = 0f, ground = ClipTheme.SUNSET)

    private val c get() = cos(Math.toRadians(tilt.toDouble())).toFloat()
    private val s get() = sin(Math.toRadians(tilt.toDouble())).toFloat()
    private val turnedWide get() = ceil(wide * c + high * abs(s) - 0.01f).toInt()
    private val turnedHigh get() = ceil(wide * abs(s) + high * c - 0.01f).toInt()

    /** Where a point of the picture is when it is mirrored and turned. */
    fun turned(p: Spot): Spot {
        val x = (if (mirrored) wide - p.x else p.x) - wide / 2f
        val y = p.y - high / 2f
        return Spot(x * c - y * s + turnedWide / 2f, x * s + y * c + turnedHigh / 2f)
    }

    /** The plate as it is read: its first corner is the left upper one also in the mirror. */
    val turnedPlate: List<Spot>? get() = plate?.map(::turned)?.let { if (mirrored) listOf(it[1], it[0], it[3], it[2]) else it }

    fun shape(): CarShape {
        val at = feet.map(::turned).sortedBy { it.x }
        val half = wide * WHEEL
        return object : CarShape {
            override val wide = turnedWide
            override val high = turnedHigh
            override val lamps = emptyList<Pair<Float, Float>>()
            override val tyres = emptyList<ClipCar.Tyre>()
            override val stands = at.map { ClipCar.Stand(it.x, it.y, half) }
            // along the wheels, and back behind the car
            override val under = listOf(at.first().let { it.x - half * 0.8f to it.y - half * 0.35f }) + at.flatMapIndexed { i, p ->
                listOfNotNull((p.x - half * 0.6f to p.y + half * 0.12f).takeIf { i > 0 }, (p.x + half * 0.6f to p.y + half * 0.12f).takeIf { i < at.size - 1 })
            } + listOf(at.last().let { it.x + half * 1.1f to it.y - half * 0.35f }) + listOf(at.last(), at.first()).map { it.x to it.y - half * 1.4f }
        }
    }

    /** Clear of what cannot be. */
    fun sound(): MyCar = copy(
        ground = if (ground in GROUNDS) ground else ClipTheme.SUNSET, size = size.coerceIn(SIZES), tilt = tilt.coerceIn(-MOST_TILT, MOST_TILT),
        feet = feet.map { Spot(it.x.coerceIn(0f, wide.toFloat()), it.y.coerceIn(0f, high.toFloat())) }, plate = plate?.takeIf { it.size == 4 },
    )

    companion object {
        const val MOST_TILT = 5f
        val SIZES = 0.6f..1.35f
        /** how many are kept */
        const val MOST = 6
        /** the looks a car can be put into */
        val GROUNDS = listOf(ClipTheme.SUNSET, ClipTheme.NIGHT, ClipTheme.PIER, ClipTheme.DISCO, ClipTheme.SNOW)
        /** half of a tyre against the length of the car */
        private const val WHEEL = 0.06f

        /** A plate where most cars have it, for the finger to put right. */
        fun plate(wide: Int, high: Int): List<Spot> {
            val w = wide * 0.09f; val h = w * 0.24f; val x = wide / 2f; val y = high * 0.72f
            return listOf(Spot(x - w, y - h), Spot(x + w, y - h), Spot(x + w, y + h), Spot(x - w, y + h))
        }
    }
}

/** The cars that are kept, and the one that is chosen. */
@Serializable
data class MyCars(val cars: List<MyCar> = emptyList(), val chosen: String? = null) {
    val now: MyCar? get() = cars.find { it.id == chosen } ?: cars.lastOrNull()
    val full: Boolean get() = cars.size >= MyCar.MOST
    fun with(car: MyCar): MyCars = if (cars.any { it.id == car.id }) copy(cars = cars.map { if (it.id == car.id) car else it }) else if (full) this else MyCars(cars + car, car.id)
    fun without(id: String): MyCars = MyCars(cars.filter { it.id != id }, chosen.takeIf { it != id })
    fun choose(id: String): MyCars = if (cars.any { it.id == id }) copy(chosen = id) else this
}
