package app.smradio.skins

import java.util.Random

/** Which photos the header shows: a few at a time, the next few every [periodMs], all of them in turn. */
object PhotoRotation {
    fun <T> pick(photos: List<T>, count: Int, nowMs: Long, periodMs: Long): List<T> {
        if (photos.size <= count) return photos
        val window = Math.floorDiv(nowMs, periodMs)
        val start = Math.floorMod(window * count, photos.size.toLong()).toInt()
        return (0 until count).map { photos[(start + it) % photos.size] }
    }
}

/** A polaroid in its area, all in fractions: [left], [top] and [size] (the width) of the area's width and height. */
data class PolaroidFrame(val left: Float, val top: Float, val size: Float, val angle: Float)

/** Polaroids lying across the area left to right, each at its own height and leaning the other way. */
object PolaroidLayout {
    /** a polaroid is taller than wide: the white strip under the photo carries the caption */
    const val HEIGHT_RATIO = 1.18f

    fun frames(count: Int, seed: Long): List<PolaroidFrame> {
        if (count <= 0) return emptyList()
        val r = Random(seed)
        val size = if (count == 1) 0.6f else minOf(0.6f, 1.25f / count)
        val maxTop = 1f - size * HEIGHT_RATIO
        val firstSign = if (r.nextBoolean()) 1f else -1f
        return (0 until count).map { i ->
            val left = if (count == 1) (1f - size) / 2 else (1f - size) * i / (count - 1)
            val sign = if (i % 2 == 0) firstSign else -firstSign
            PolaroidFrame(left, maxTop * r.nextFloat(), size, sign * (4f + 6f * r.nextFloat()))
        }
    }
}

/** The collage: the header's width cut into slices of slightly different widths. */
object CollageLayout {
    fun slices(count: Int, seed: Long): List<Float> {
        if (count <= 0) return emptyList()
        val r = Random(seed)
        val weights = List(count) { 1f + 0.6f * r.nextFloat() }
        val sum = weights.sum()
        return weights.map { it / sum }
    }
}
