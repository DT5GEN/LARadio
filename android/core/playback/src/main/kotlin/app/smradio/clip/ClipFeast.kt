package app.smradio.clip

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The small pictures that move in the looks of the New Year; each is drawn once. */
enum class Bit { DOT, SPOT, GLOW, FLAKE, PAPER, TILE, BEAM, BALL, HOOK, BULB, BURST, SLEIGH, BODY, HEAD, WINK, GLASSES, HAT, MITT }

/** Something that stands: the point [fromX], [fromY] of the drawing [group] is put to [x], [y]. */
data class Put(val group: String, val fromX: Float, val fromY: Float, val x: Float, val y: Float, val wide: Float = 1f, val high: Float = wide, /** out of focus */ val blur: Float = 0f)

/** Lamps on a wire that hangs through [sag] in its middle. */
class Garland(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val sag: Float, private val lamps: Int, private val first: Int, private val size: Float = 1f, private val glow: Float = 1f) {
    fun at(t: Float): Pair<Float, Float> = x0 + (x1 - x0) * t to y0 + (y1 - y0) * t + sag * 4 * t * (1 - t)
    val lit: List<Lamp> get() = List(lamps) { i -> at((i + 0.5f) / lamps).let { (x, y) -> Lamp(x, y + 1.5f * size, (i + first) % ClipFeast.LAMPS.size, size, glow) } }
}

class Lamp(val x: Float, val y: Float, val color: Int, val size: Float, val glow: Float)

/**
 * What the looks of the New Year add to [ClipScene] (D-258). Everything comes from the second of the video and from
 * seeds that stay the same, so the window, the filming and the ready file show the same picture.
 */
internal class ClipFeast(private val scene: ClipScene) {
    private val theme = scene.theme.ground
    private val car = scene.place != null
    private val look = scene.look
    private val cover = look == ClipLook.COVER
    /** what the words and the video stand on */
    private val inside: Area = scene.frame ?: scene.panel!!
    private val quiet = listOf(Area(inside.left - 2, inside.top - 2, inside.right + 2, inside.bottom + 2), scene.brand)

    // things that stand, from the back to the front

    /** in the sky, behind the sea */
    val sky: List<Put> = if (theme != ClipTheme.SNOW) emptyList() else when (look) {
        ClipLook.COVER -> moon(80f, 96f, 1f)
        ClipLook.TALL -> moon(97f, 29f, 0.7f)
        ClipLook.WIDE -> moon(84f, 24f, 0.75f)
    }
    private fun moon(x: Float, y: Float, k: Float) = listOf(Put("halo", 0f, 0f, x, y, k, blur = 3f), Put("moon", 0f, 0f, x, y, k))

    /** under the wide frame its place is taken by the car */
    private val hasTree = theme == ClipTheme.SNOW && !(car && look == ClipLook.WIDE)
    private val tree = when (look) { ClipLook.COVER -> Put("tree", 97f, 150f, 97f, 150f); ClipLook.TALL -> Put("tree", 97f, 150f, 101f, 62f, 0.85f); ClipLook.WIDE -> Put("tree", 97f, 150f, 99f, 152f, 0.62f) }

    /** before the wheel, behind the player */
    val ground: List<Put> = buildList {
        val shore = if (cover) Put("shore", 0f, 0f, 0f, 66f) else null
        if (theme == ClipTheme.PIER) {
            add(if (cover) Put("palm0", 0f, 0f, 0f, 0f) else Put("palm0", 7f, 139f, 7f, 59f, 0.95f))
            add(if (cover) Put("palm1", 0f, 0f, 0f, 0f) else Put("palm1", 102f, 141f, 102f, 59f, 0.95f))
        }
        shore?.let(::add)
        if (hasTree) add(tree)
        if (cover) add(Put("dunes", 0f, 0f, 0f, 66f))
        if (hasTree) add(tree.copy(group = "star", fromX = 97f))
    }

    /** on the lit frame */
    val ledge: Put? = if (theme != ClipTheme.SNOW) null else if (cover) Put("ledge", 0f, 31f, 0f, inside.top) else Put("ledge", 54f, 31f, (inside.left + inside.right) / 2, inside.top, (inside.width + 2.8f) / 92.8f, 0.6f)

    /** before the sand in front of the player */
    val front: List<Put> = if (theme != ClipTheme.SNOW || car) emptyList() else {
        val (x, y, k) = when (look) { ClipLook.COVER -> Triple(19f, 149f, 1f); ClipLook.TALL -> Triple(14.5f, 171f, 0.85f); ClipLook.WIDE -> Triple(12f, 166f, 0.72f) }
        listOf(Put("snowman", 0f, 0f, x, y, k), Put("drift", 0f, 0f, x, y, k, blur = 0.35f))
    }

    val garlands: List<Garland> = when (theme) {
        ClipTheme.PIER -> buildList {
            if (cover) { add(Garland(12f, 97f, 54f, 95f, 4f, 8, 0)); add(Garland(54f, 95f, 98f, 97f, 4f, 8, 3)) }
            // on the frame of a video the lamps are higher: they do not hang into it
            val y = inside.top - if (cover) 1f else 3.4f
            val middle = (inside.left + inside.right) / 2
            val lamps = if (look == ClipLook.TALL) 6 else 8
            add(Garland(inside.left, y, middle, y - 0.4f, 2f, lamps, 1, glow = 0.5f)); add(Garland(middle, y - 0.4f, inside.right, y, 2f, lamps, 4, glow = 0.5f))
        }
        ClipTheme.DISCO -> List(3) { i -> Garland(i * 36f, -1f, i * 36f + 36, -1f, if (cover && !scene.words) 6f else 3f, 6, i * 2) }
        ClipTheme.SNOW -> if (!hasTree) emptyList() else listOf(Triple(112f, 4f, 0), Triple(122f, 5f, 2), Triple(132f, 5.5f, 4)).map { (y, w, k) ->
            fun x(v: Float) = tree.x + (v - tree.fromX) * tree.wide
            fun y(v: Float) = tree.y + (v - tree.fromY) * tree.wide
            Garland(x(96 - w), y(y), x(96.5f + w), y(y + 3), 1.6f * tree.wide, 4, k, tree.wide)
        }
        else -> emptyList()
    }
    private val lamps: List<Lamp> = garlands.flatMap { it.lit } + if (!hasTree) emptyList() else
        listOf(-12f to 3f, -7f to -3f, 0f to -5f, 8f to -2f, 10f to 4f).mapIndexed { i, (x, y) -> Lamp(tree.x + (94 + x - tree.fromX) * tree.wide, tree.y + (106 + y + 2.5f - tree.fromY) * tree.wide, i, tree.wide, 1f) }
            .filter { it.x < inside.left - 4 || it.x > inside.right + 4 || it.y > inside.bottom + 4 || it.y < inside.top - 4 }

    // things that move

    /** under the wide frame its place is taken by the car */
    private val hasBall = theme == ClipTheme.DISCO && !(car && look == ClipLook.WIDE)
    private val ballX: Float
    private val ballY: Float
    private val ballR: Float
    /** where the thread of the ball begins */
    private val thread: Float

    init {
        when (look) {
            ClipLook.COVER -> { ballX = 83f; ballY = max(94f, inside.bottom + 14); ballR = 10.5f; thread = inside.bottom }
            ClipLook.TALL -> { ballX = 98.5f; ballY = 66f; ballR = 8f; thread = -1f }
            ClipLook.WIDE -> { ballX = 96.5f; ballY = inside.bottom + 12.5f; ballR = 8f; thread = inside.bottom }
        }
    }

    private class Flake(val x: Float, val y: Float, val size: Float, val fall: Float, val turn: Float)
    private val flakes: List<Flake> = Random(21).let { r -> List(when (theme) { ClipTheme.PIER -> 45; ClipTheme.DISCO -> 70; ClipTheme.SNOW -> 130; else -> 0 }) { Flake(r.nextFloat() * 108, r.nextFloat() * 192, 0.35f + r.nextFloat() * 0.8f, 6 + r.nextFloat() * 9, r.nextFloat() * 6.28f) } }

    private class Spot(val x: Float, val y: Float, val color: Int, val size: Float)
    private val spots: List<Spot> = if (theme != ClipTheme.DISCO) emptyList() else Random(5).let { r -> List(80) { Spot(r.nextFloat() * 2 - 1, r.nextFloat(), (LAMPS + WHITE)[r.nextInt(LAMPS.size + 1)], 0.8f + r.nextFloat() * 1.1f) } }
    private val tints = Random(3).let { r -> FloatArray(400) { r.nextFloat() } }

    /** Behind the wheel. */
    fun far(t: Float): List<Sprite> = when (theme) {
        ClipTheme.DISCO -> when (look) {
            ClipLook.COVER -> listOf(Triple(13f, 95f, 11f), Triple(24f, 12f, 9f), Triple(92f, 10f, 9f))
            ClipLook.TALL -> listOf(Triple(9f, 34f, 8f), Triple(10f, 15f, 7f), Triple(98f, 22f, 8f))
            ClipLook.WIDE -> listOf(Triple(54f, 26f, 8f), Triple(12f, 20f, 8f), Triple(95f, 18f, 8f))
        }.mapIndexed { i, (x, y, r) ->
            val p = (t * 0.55f + i * 0.37f).mod(1f)
            val k = min(1f, 0.15f + p * 1.1f) * r / 10
            Sprite.Piece(Bit.BURST, x, y, k, k, kind = i, shown = min(1f, p / 0.06f) * min(1f, (1 - p) / 0.3f), adds = true)
        }
        ClipTheme.SNOW -> listOf(Sprite.Piece(Bit.SLEIGH, 125 - (t + 5).mod(20f) * 7.5f, when (look) { ClipLook.COVER -> 91f; ClipLook.TALL -> 31f; ClipLook.WIDE -> 24f }))
        else -> emptyList()
    }

    /** Behind the player and the frame. */
    fun beams(t: Float): List<Sprite> = if (!hasBall) emptyList() else List(7) { i ->
        Sprite.Piece(Bit.BEAM, ballX, ballY, if (cover) 1f else 2f, 1f, degrees = 20 + i * 24 + 8 * sin(t * 1.4f + i), shown = 0.225f, color = LAMPS[i % LAMPS.size], adds = true)
    }

    /** The lamps, the ball and its light. */
    fun shine(t: Float, bass: Float): List<Sprite> = buildList {
        for ((i, l) in lamps.withIndex()) {
            val on = 0.5f + 0.5f * sin(t * 4 + i * 2.1f)
            val k = l.size * l.glow
            add(Sprite.Piece(Bit.GLOW, l.x, l.y, k, k, shown = 0.56f * (0.35f + 0.65f * on), color = LAMPS[l.color], adds = true))
            add(Sprite.Piece(Bit.BULB, l.x, l.y, l.size, l.size, kind = l.color, shown = 0.35f + 0.65f * (0.35f + 0.65f * on)))
        }
        if (hasTree) (2.3f * tree.wide).let { add(Sprite.Piece(Bit.GLOW, tree.x + (94 - 97) * tree.wide, tree.y - 50 * tree.wide, it, it, shown = 0.56f, color = GOLD, adds = true)) }
        if (theme == ClipTheme.DISCO) lights(t, bass)
        if (hasBall) ball(t, bass)
    }

    /** [nod], [late]: the bass, calmed down, now and a moment ago. */
    fun guest(t: Float, nod: Float, late: Float): List<Sprite> = buildList { if (theme == ClipTheme.PIER) santa(t, nod, late) }

    private fun MutableList<Sprite>.lights(t: Float, bass: Float) {
        val top = if (look == ClipLook.WIDE) 122f else 134f
        for (s in spots) {
            val x = 54 + ((s.x + t * 0.09f + 1).mod(2f) - 1) * (58 + 10 * s.y)
            val y = top + s.y * (190 - top)
            val k = s.size * (1 + s.y * 0.5f)
            val room = room(x, y, k + 1)
            // they lie on the sand, not on the player
            val onPlayer = !cover && !car && x in scene.boxX + 22 * scene.boxScale..scene.boxX + 84 * scene.boxScale && y < scene.boxY + 76 * scene.boxScale
            if (room > 0 && !onPlayer) add(Sprite.Piece(Bit.SPOT, x, y, k, k / 2, shown = room * (0.3f + 0.3f * bass), color = s.color, adds = true))
        }
    }

    private fun MutableList<Sprite>.ball(t: Float, bass: Float) {
        // the words and the video are near: what shines does not go over them
        val halo = if (cover) (ballY - inside.bottom) / 6 else 1.76f
        add(Sprite.Piece(Bit.GLOW, ballX, ballY, halo, halo, shown = 0.25f + 0.25f * bass, color = 0xC9A6FF, adds = true))
        add(Sprite.Stick(ballX, thread, ballX, ballY - ballR, 0.5f, THREAD))
        add(Sprite.Piece(Bit.BALL, ballX, ballY, ballR / 10.5f))
        for (j in 0 until ROWS) {
            val la = (j + 0.5f) / ROWS * PI.toFloat() - PI.toFloat() / 2
            val h = PI.toFloat() / ROWS * 0.43f
            val rr = cos(la)
            val n = max(4, (18 * rr).toInt())
            val w = PI.toFloat() / n * 0.43f
            for (i in 0 until n * 2) {
                val lo = (i.toFloat() / n * PI.toFloat() + t * 0.8f).mod(2 * PI.toFloat()) - PI.toFloat()
                if (abs(lo) > 1.45f) continue
                val k = tints[(j * 37 + i) % 400]
                val hot = k > 0.86f
                val light = 0.35f + 0.65f * max(0f, cos(lo + 0.5f) * cos(la + 0.5f)) + (if (hot) 0.4f else 0f) + 0.2f * bass
                val x0 = sin(lo - w) * rr; val x1 = sin(lo + w) * rr
                val y0 = sin(la - h); val y1 = sin(la + h)
                add(Sprite.Piece(Bit.TILE, ballX + (x0 + x1) / 2 * ballR, ballY + (y0 + y1) / 2 * ballR, max(0.1f, (x1 - x0) * ballR), (y1 - y0) * ballR, shown = min(1f, light), color = if (hot) WHITE else TILES[(k * 4.6f).toInt() % 4]))
            }
        }
        add(Sprite.Piece(Bit.HOOK, ballX, ballY, ballR / 10.5f))
    }

    /** He comes up in the right lower corner, beside the player: that is the button of the filming. */
    private fun MutableList<Sprite>.santa(t: Float, nod: Float, late: Float) {
        val s = Santa.at(t, nod, late) ?: return
        val (toX, toY, k) = when (look) { ClipLook.COVER -> Triple(94.5f, 154f, 1f); ClipLook.TALL -> Triple(100.5f, 166f, 0.8f); ClipLook.WIDE -> Triple(103.5f, 160f, 0.76f) }
        fun x(v: Float) = toX + (v - 94.5f) * k
        fun y(v: Float) = toY + (v - 154) * k
        val size = 1.05f * k
        add(Sprite.Piece(Bit.BODY, x(s.x), y(s.y), size, size, s.lean))
        for ((color, wide) in listOf(0x6B0F1E to 8.8f, 0xD92B3A to 7.5f)) {
            add(Sprite.Stick(x(s.shoulderX), y(s.shoulderY), x(s.elbowX), y(s.elbowY), wide * k, color))
            add(Sprite.Stick(x(s.elbowX), y(s.elbowY), x(s.wristX), y(s.wristY), wide * k, color))
        }
        add(Sprite.Piece(Bit.MITT, x(s.wristX), y(s.wristY), size, size, s.hand))
        /** a point of the head, which nods around the neck, on the body, which leans */
        fun head(bit: Bit, px: Float, py: Float, more: Float = 0f) {
            val (nx, ny) = Santa.turned(px - 1, py + s.sink - 15, s.nod)
            val (bx, by) = Santa.turned((nx + 1) * 1.05f, (ny + 15) * 1.05f, s.lean)
            add(Sprite.Piece(bit, x(s.x + bx), y(s.y + by), size, size, s.lean + s.nod + more))
        }
        head(if (s.winks) Bit.WINK else Bit.HEAD, 0f, 0f)
        head(Bit.GLASSES, 0f, s.glasses)
        head(Bit.HAT, 1f, -6.4f, s.hat)
    }

    /** Before everything but the lines of the screen. */
    fun fall(t: Float): List<Sprite> = buildList {
        for (f in flakes) {
            val y = (f.y + t * f.fall).mod(196f) - 2
            val x = (f.x + 2.2f * sin(t * 0.9f + f.turn)).mod(108f)
            val room = room(x, y, 0f)
            if (room == 0f) continue
            when {
                theme == ClipTheme.DISCO && !car -> add(Sprite.Piece(Bit.PAPER, x, y, 1f, abs(cos(t * 3 + f.turn)), (f.turn * 57 + t * 160).mod(360f), shown = room, color = LAMPS[(f.turn * 10).toInt() % LAMPS.size]))
                f.size > 1 -> add(Sprite.Piece(Bit.FLAKE, x, y, f.size * 1.7f, f.size * 1.7f, shown = room))
                else -> add(Sprite.Piece(Bit.DOT, x, y, f.size * 0.75f, f.size * 0.75f, shown = room * if (f.size > 0.7f) 0.95f else 0.55f))
            }
        }
    }

    /** 0: over the words, the name of the radio or the video; near to them it fades. */
    private fun room(x: Float, y: Float, size: Float): Float = quiet.minOf { a ->
        val away = maxOf(a.left - x, x - a.right, a.top - y, y - a.bottom) - size
        (away / 2).coerceIn(0f, 1f)
    }

    companion object {
        val LAMPS = listOf(0xFF4D5E, 0xFFC23D, 0x4DE38A, 0x54B8FF, 0xFF7BD5)
        private val TILES = listOf(0xCFE6FF, 0xF6B8FF, 0xA9C3FF, 0xFFD1EA)
        const val WHITE = 0xFFFFFF
        private const val GOLD = 0xFFD84D
        private const val THREAD = 0xD7C7FF
        private const val ROWS = 9
    }
}

/**
 * Santa in one moment, put together of parts that hang on each other, so that nothing comes off: the body, the upper arm,
 * the forearm, the mitten; the body, the head, the hat. He comes up, waves, nods with the bass, winks over his glasses
 * and hides, once in six seconds.
 */
internal class Santa private constructor(
    val x: Float, val y: Float, val lean: Float, val shoulderX: Float, val shoulderY: Float, val elbowX: Float, val elbowY: Float, val wristX: Float, val wristY: Float,
    val hand: Float, /** of the head */ val nod: Float, /** how deep it goes with it */ val sink: Float, val hat: Float, /** how far the glasses are down */ val glasses: Float, val winks: Boolean,
) {
    companion object {
        /** null: he is not there. */
        fun at(t: Float, nod: Float, late: Float): Santa? {
            val p = t.mod(6f)
            fun ease(v: Float) = v * v * (3 - 2 * v)
            val k = when {
                // a little too far, and back
                p < 0.7f -> (p / 0.7f - 1).let { v -> 1 + 2.4f * v * v * v + 1.4f * v * v }
                p < 4.3f -> 1f
                p < 4.9f -> 1 - ease((p - 4.3f) / 0.6f)
                else -> return null
            }
            val turn = 2 * PI.toFloat() * p
            val x = 94.5f + (1 - k) * 38
            val y = 154 + (1 - k) * 16 + 0.7f * abs(sin(turn))
            val lean = -13 + 1.6f * sin(turn)
            val (sx, sy) = turned(-9f, 24f, lean)
            val up = Math.toRadians(166.0 + 5 * sin(turn - 0.6f))
            val ex = x + sx + 10.5f * cos(up).toFloat()
            val ey = y + sy + 10.5f * sin(up).toFloat()
            val fore = -105 + 21 * sin(turn)
            val f = Math.toRadians(fore.toDouble())
            val down = ease(((p - 2.5f) / 0.25f).coerceIn(0f, 1f)) * (1 - ease(((p - 3.7f) / 0.25f).coerceIn(0f, 1f)))
            // in the silence the head sways slowly by itself
            val calm = sin(turn / 3)
            fun nods(bass: Float) = (bass * 2 - 0.6f).coerceAtMost(1f) * min(1f, bass * 4) + 0.35f * calm * (1 - min(1f, bass * 4))
            return Santa(
                x, y, lean, x + sx, y + sy, ex, ey, ex + 10 * cos(f).toFloat(), ey + 10 * sin(f).toFloat(), hand = fore + 90 + 9 * sin(turn - 0.7f),
                nod = 4.2f * nods(nod), sink = 0.5f * nods(nod), hat = 5 * nods(late), glasses = 2.1f * down, winks = p > 2.95f && p < 3.35f,
            )
        }

        fun turned(x: Float, y: Float, degrees: Float): Pair<Float, Float> {
            val a = Math.toRadians(degrees.toDouble())
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            return x * c - y * s to x * s + y * c
        }
    }
}
