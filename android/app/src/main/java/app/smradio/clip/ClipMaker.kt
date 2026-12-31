package app.smradio.clip

import android.content.Context
import androidx.core.net.toUri
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording
import app.smradio.share.AacToM4a
import app.smradio.share.Mp4Tags
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import kotlin.math.roundToInt

/** What is heard in a video with a picture of the listener's own. */
enum class ClipSound(/** how loud the song is before the listener has said */ val level: Float) {
    SONG(1f),
    /** quieter beside the sound of the video */
    BOTH(0.55f),
    /** the song is added later, in the app where it is posted */
    NO_SONG(1f),
}

/** Everything about one video. */
data class ClipOrder(
    val rec: Recording, val range: ClipRange, val style: ClipStyle, val words: ClipWords,
    val own: OwnMedia? = null, val shift: Shift = Shift(), val sound: ClipSound = ClipSound.SONG, /** with [ClipSound.NO_SONG]: the video's own sound stays */ val ownSound: Boolean = true,
    /** the voice said while the video was filmed, as long as the piece */ val voice: Pcm? = null,
    /** how loud the song is at every moment */ val line: VolumeLine = VolumeLine.flat(sound.level),
    /** the lines of the song; they are seen when the look has room for them */ val sung: SungLines = SungLines.NONE,
)

/** Why there is no file. */
enum class ClipProblem { SPACE, CODEC, SONG, VIDEO, OTHER }

class ClipException(val problem: ClipProblem, cause: Throwable? = null) : IOException(problem.name + (cause?.let { ": ${it.javaClass.simpleName} ${it.message}" } ?: ""), cause)

/** Makes the files that are sent. All of it is slow and blocks; [alive] false: it is not wanted any more, null comes back. */
interface ClipWorks {
    /** The song is kept in the memory meanwhile, its pieces are there at once until [forget]. */
    fun loudness(rec: Recording, columns: Int, alive: () -> Boolean, onPart: (FloatArray) -> Unit): FloatArray
    /** the piece as it will be heard, soft at its edges */
    fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean): Pcm?
    /** To listen to it soon: [begin] gets the piece, its end may still be coming. False: it cannot be read. */
    fun listen(rec: Recording, range: ClipRange, alive: () -> Boolean, begin: (Pcm) -> Unit): Boolean = piece(rec, range, alive)?.also(begin) != null
    fun sound(rec: Recording, range: ClipRange, alive: () -> Boolean): File?
    /** the sound of the listener's own video for [ms], around if it is shorter */
    fun voice(own: OwnMedia, ms: Long, alive: () -> Boolean): Pcm?
    fun video(order: ClipOrder, alive: () -> Boolean, onPart: (Float) -> Unit): File?
    /** How long a second of a video takes to be made, in seconds, by the last one made on this phone. */
    fun pace(own: Boolean): Float = USUAL_PACE
    /** The kept song is not needed any more. */
    fun forget() = Unit

    companion object { const val USUAL_PACE = 0.22f }
}

/** Remembers how fast this phone is. */
interface ClipPace { fun of(own: Boolean): Float; fun keep(own: Boolean, pace: Float) }

internal class ClipMaker(private val context: Context, private val files: ClipFiles, private val pace: ClipPace) : ClipWorks {
    private val room = DiskRoom(files)
    private fun reader(uri: android.net.Uri) = PcmReader(context, uri, room)
    override fun pace(own: Boolean): Float = pace.of(own)

    override fun loudness(rec: Recording, columns: Int, alive: () -> Boolean, onPart: (FloatArray) -> Unit): FloatArray {
        forget()
        val ms = rec.durationSec * 1000L
        return reader(rec.uri.toUri()).loudness(ms, columns, alive, { rate ->
            if (!WholeSong.fits(ms)) null
            else try { WholeSong(rate, ms, room).also { if (alive()) kept = rec.id to it } } catch (e: IOException) { DebugLog.w(TAG, "песня не хранится: ${e.message}"); null }
        }, onPart)
    }

    @Volatile private var kept: Pair<String, WholeSong>? = null
    override fun forget() { kept = null }

    override fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean): Pcm? = try {
        (kept?.takeIf { it.first == rec.id }?.second?.piece(range)?.at(PcmReader.RATE) ?: reader(rec.uri.toUri()).read(range, alive))?.takeIf { it.frames > 0 }?.faded()
    } catch (e: ClipException) {
        throw e
    } catch (e: Exception) {
        DebugLog.w(TAG, "отрывок не прочитан: ${e.javaClass.simpleName} ${e.message}")
        null
    }

    override fun listen(rec: Recording, range: ClipRange, alive: () -> Boolean, begin: (Pcm) -> Unit): Boolean = try {
        fun kept() = kept?.takeIf { it.first == rec.id }?.second?.let { it.piece(range) ?: it.begun(range) }
        var there = kept()
        // the window has just been opened: the beginning of the song is on its way, a second reader would only be slower
        var waited = 0L
        while (there == null && range.startMs < NEAR_MS && WholeSong.fits(rec.durationSec * 1000L) && waited < WAIT_MS && alive()) { Thread.sleep(STEP_MS); waited += STEP_MS; there = kept() }
        if (there != null) { begin(there.faded()); true } else reader(rec.uri.toUri()).flow(range, alive, begin)
    } catch (e: Exception) {
        DebugLog.w(TAG, "отрывок не прочитан: ${e.javaClass.simpleName} ${e.message}")
        false
    }

    override fun sound(rec: Recording, range: ClipRange, alive: () -> Boolean): File? = make(files.room(ClipCost.soundBytes(range.lengthMs) * 2), alive) { work ->
        val pcm = piece(rec, range, alive) ?: if (alive()) throw ClipException(ClipProblem.SONG) else return@make null
        Mp4Writer.soundOnly(pcm, work, alive)
        if (!alive()) return@make null
        files.done(AacToM4a.nameOf(rec, ".m4a")).also { it.writeBytes(Mp4Tags.write(work.readBytes(), rec.title, rec.artist)) }
    }

    override fun video(order: ClipOrder, alive: () -> Boolean, onPart: (Float) -> Unit): File? {
        val moves = order.own != null
        val bits = ClipCost.bits(order.range.lengthMs, moves)
        return make(files.room(ClipCost.bytes(order.range.lengthMs, moves, order.style.scene.theme.festive)), alive) { work ->
            val begun = System.currentTimeMillis()
            val heard = heard(order, alive) ?: return@make null
            if (!alive()) return@make null
            val frames = (order.range.lengthMs * SoundMotion.FPS / 1000).toInt()
            val silence = Pcm.silence(PcmReader.RATE, order.range.lengthMs)
            // two things that do not need each other: at the same time
            val packing = FutureTask { PackedSound.of(heard.song?.let { ClipMix.of(it, order.line, heard.own) } ?: heard.own ?: silence, alive) }.also { Thread(it, "clip-pack").start() }
            // the speakers play the song: a voice beside it does not move them
            val motion = SoundMotion.of(heard.song ?: heard.own ?: silence, frames) { onPart(it * SOUND_PART); alive() }.let { if (heard.song != null) it.along(order.line) else it }
            val packed = try { packing.get() } catch (e: ExecutionException) { if (!alive()) return@make null; throw e.cause as? Exception ?: e }
            val sounded = System.currentTimeMillis()
            draw(order, motion, packed, frames, bits, work, alive) { onPart(SOUND_PART + it * (1 - SOUND_PART)) }
            if (!alive()) return@make null
            val ms = System.currentTimeMillis() - begun
            files.done(AacToM4a.nameOf(order.rec, ".mp4")).also {
                if (!work.renameTo(it)) throw IOException("not renamed")
                pace.keep(moves, ms.toFloat() / order.range.lengthMs)
                DebugLog.i(TAG, "ролик готов: ${order.range.lengthMs / 1000} с, ${order.style.scene.look} ${order.style.scene.theme}${if (order.style.scene.mine != null) " со своей машиной" else ""}${if (order.style.scene.words) " со словами" else ""}, ${it.length() / 1024} КБ, за $ms мс (звук ${sounded - begun} мс), ${(frames * 1000f / ms).roundToInt()} кадров/с")
            }
        }
    }

    /** The sounds of a video, apart from each other and exactly as long as its picture. */
    private class Heard(val song: Pcm?, val own: Pcm?)

    private fun heard(order: ClipOrder, alive: () -> Boolean): Heard? {
        val count = (order.range.lengthMs * PcmReader.RATE / 1000).toInt()
        val own = order.voice?.fitted(count, around = false)?.faded() ?: order.own?.takeIf { it.sound && (order.sound == ClipSound.BOTH || order.sound == ClipSound.NO_SONG && order.ownSound) }?.let { voice(it, order.range.lengthMs, alive) }?.faded()
        if (order.own != null && order.sound == ClipSound.NO_SONG) return Heard(null, own)
        val song = piece(order.rec, order.range, alive)?.fitted(count, around = false) ?: return if (alive()) throw ClipException(ClipProblem.SONG) else null
        return Heard(song, own)
    }

    override fun voice(own: OwnMedia, ms: Long, alive: () -> Boolean): Pcm? = try {
        // a shorter video goes around, and its sound with it: so long is one round
        val round = own.durationMs.coerceIn(1, ms)
        reader(own.uri).read(ClipRange(0, round), alive)?.fitted((round * PcmReader.RATE / 1000).toInt(), around = false)?.fitted((ms * PcmReader.RATE / 1000).toInt(), around = true)
    } catch (e: ClipException) {
        throw e
    } catch (e: Exception) {
        DebugLog.w(TAG, "звук своего видео не прочитан: ${e.message}")
        null
    }

    private fun draw(order: ClipOrder, motion: SoundMotion, sound: PackedSound, frames: Int, bits: Int, into: File, alive: () -> Boolean, onPart: (Float) -> Unit) {
        val scene = order.style.scene
        val art = ClipArt(context, order.style, order.words)
        val out = Mp4Writer(into, sound)
        var encoder: PictureEncoder? = null
        var gl: Gl? = null
        var film: OwnFrames? = null
        try {
            val e = coded(ClipProblem.CODEC) { PictureEncoder(out, bits) }.also { encoder = it }
            val g = coded(ClipProblem.CODEC) { Gl() }.also { gl = it }
            val target = g.surface(e.surface)
            g.current(target)
            val painter = ClipPainter(art)
            val part = order.own?.let { own -> scene.window?.let { VideoFit.part(own.width, own.height, it, order.shift) } } ?: Area(0f, 0f, 1f, 1f)
            val photo = order.own?.takeIf { it.photo }?.let { own ->
                val b = OwnMedia.picture(context, own.uri, PictureEncoder.HEIGHT)?.first ?: throw ClipException(ClipProblem.VIDEO)
                OwnPicture(Gl.texture(b), outside = false, part = part).also { b.recycle() }
            }
            if (order.own != null && photo == null) film = coded(ClipProblem.VIDEO) { OwnFrames(context, order.own) }
            for (i in 0 until frames) {
                if (!alive()) return
                val own = photo ?: film?.let { f -> coded(ClipProblem.VIDEO) { f.at(i * 1_000_000L / SoundMotion.FPS, part, alive) } }
                painter.draw(scene.at(i.toFloat() / SoundMotion.FPS, motion.bars(i), motion.bass(i), order.sung.at(i * 1000L / SoundMotion.FPS), motion.nod(i), motion.nod(i - SoundMotion.LATE)), own, 0, 0, PictureEncoder.WIDTH, PictureEncoder.HEIGHT)
                g.time(target, i * 1_000_000_000L / SoundMotion.FPS)
                check(g.show(target)) { "the encoder does not take a picture" }
                e.drain()
                if (i % 10 == 0) onPart(i.toFloat() / frames)
            }
            e.drain(end = true)
            out.end()
            onPart(1f)
        } finally {
            film?.release()
            gl?.release()
            encoder?.release()
            out.drop()
            art.release()
        }
    }

    private inline fun <T> coded(problem: ClipProblem, what: () -> T): T = try { what() } catch (e: ClipException) { throw e } catch (e: Exception) { throw ClipException(problem, e) }

    /** [what] writes into a file that is gone afterwards, whatever happens. */
    private fun make(room: Boolean, alive: () -> Boolean, what: (File) -> File?): File? {
        if (!room) throw ClipException(ClipProblem.SPACE)
        val work = files.work()
        try {
            return what(work)
        } catch (e: Exception) {
            if (!alive()) return null
            DebugLog.e(TAG, "не вышло: ${e.javaClass.simpleName} ${e.message}", e)
            throw e as? ClipException ?: ClipException(if (files.room(1)) ClipProblem.OTHER else ClipProblem.SPACE, e)
        } finally {
            work.delete()
        }
    }

    companion object {
        const val TAG = "Clip"
        /** of the whole work */
        private const val SOUND_PART = 0.12f
        private const val NEAR_MS = 10_000L
        private const val WAIT_MS = 300L
        private const val STEP_MS = 10L
    }
}

/** The folder of the files that are sent; [root] is in the cache. */
class ClipFiles(private val root: File, private val free: () -> Long = { root.apply { mkdirs() }.usableSpace }) {
    /** Is there room for so many bytes, and some to spare. */
    fun room(bytes: Long): Boolean = free() > bytes + SPARE

    fun work(): File = File(root.apply { mkdirs() }, "work-${System.nanoTime()}.tmp")

    /** Every ready file in a folder of its own: another app sees its name. */
    fun done(name: String): File = File(File(root, "clip-${System.nanoTime()}").apply { mkdirs() }, name)

    fun delete(file: File) { (file.parentFile?.takeIf { it.parentFile == root } ?: file).deleteRecursively() }

    /** What is left of works that broke off, and what was sent long ago. */
    fun tidy(now: Long = System.currentTimeMillis()) = root.listFiles().orEmpty().filter { (it.name.endsWith(".tmp") && now - it.lastModified() > HOUR) || now - it.lastModified() > 24 * HOUR }.forEach { it.deleteRecursively() }

    private companion object {
        const val SPARE = 50_000_000L
        const val HOUR = 3_600_000L
    }
}
