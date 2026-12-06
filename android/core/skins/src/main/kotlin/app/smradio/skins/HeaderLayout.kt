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

/**
 * A polaroid in its area: [left] and [size] (its width) in fractions of the area's width, [top] in fractions of its
 * height.
 */
data class PolaroidFrame(val left: Float, val top: Float, val size: Float, val angle: Float)

/** Polaroids lying across the area left to right, each at its own height and leaning the other way. */
object PolaroidLayout {
    /** a polaroid is taller than wide: the white strip under the photo carries the caption */
    const val HEIGHT_RATIO = 1.18f

    /**
     * How much of the width the polaroids cover together (they overlap). 06.12: 15 % larger cards; later that day
     * spread wider in a wider area, so the card below shows about two thirds.
     */
    const val COVER = 1.3f

    /** [aspect]: the area's width divided by its height; a polaroid is never taller than the area. */
    fun frames(count: Int, seed: Long, aspect: Float = 1f): List<PolaroidFrame> {
        if (count <= 0) return emptyList()
        val r = Random(seed)
        val wanted = if (count == 1) 0.69f else minOf(0.69f, COVER / count)
        val size = minOf(wanted, 1f / (HEIGHT_RATIO * aspect))
        val maxTop = (1f - size * HEIGHT_RATIO * aspect).coerceAtLeast(0f)
        val firstSign = if (r.nextBoolean()) 1f else -1f
        return (0 until count).map { i ->
            val left = if (count == 1) (1f - size) / 2 else (1f - size) * i / (count - 1)
            val sign = if (i % 2 == 0) firstSign else -firstSign
            PolaroidFrame(left, maxTop * r.nextFloat(), size, sign * (4f + 2f * r.nextFloat()))
        }
    }
}

/** One photo of the collage: x of its four corners; the top is at y = 0, the bottom at the area's height. */
data class CollageQuad(val topLeft: Float, val topRight: Float, val bottomRight: Float, val bottomLeft: Float)

/** The collage: the header's width cut into slices of slightly different widths, with slanted dark gaps. */
object CollageLayout {
    /** the gaps lean like the panels of a game cover; 06.12: the photos read as one picture without them */
    const val SLANT_DEG = 12f

    fun slices(count: Int, seed: Long): List<Float> {
        if (count <= 0) return emptyList()
        val r = Random(seed)
        val weights = List(count) { 1f + 0.6f * r.nextFloat() }
        val sum = weights.sum()
        return weights.map { it / sum }
    }

    /**
     * The photos' outlines in pixels: inner edges lean by [slantDeg] (the top further right), neighbours are [gap]
     * apart at every height, the outer edges reach past the area so no corner is left empty.
     */
    fun quads(slices: List<Float>, width: Float, height: Float, gap: Float, slantDeg: Float = SLANT_DEG): List<CollageQuad> {
        val dx = Math.tan(Math.toRadians(slantDeg.toDouble())).toFloat() * height / 2
        val last = slices.lastIndex
        var x = 0f
        return slices.mapIndexed { i, share ->
            val x0 = x
            val x1 = x + share * width
            x = x1
            val left = x0 + gap / 2
            val right = x1 - gap / 2
            CollageQuad(
                topLeft = if (i == 0) -2 * dx else left + dx,
                topRight = if (i == last) width + 2 * dx else right + dx,
                bottomRight = if (i == last) width + 2 * dx else right - dx,
                bottomLeft = if (i == 0) -2 * dx else left - dx,
            )
        }
    }
}
