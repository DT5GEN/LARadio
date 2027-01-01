package app.smradio.clip

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Choreographer
import android.view.Surface
import app.smradio.debug.DebugLog
import java.io.File
import kotlin.math.roundToInt

/** What moves the picture: asked for every frame. */
class FilmPulse(/** null: it is not known yet */ val motion: () -> SoundMotion?, /** the place of the song that is heard now, less than 0: it has not begun */ val songMs: () -> Long, /** the lines of the song */ val sung: () -> SungLines, /** 0..1 */ val level: (Long) -> Float)

/** The frame on the screen, alive: with the camera in its window while it is filmed, with the filmed video afterwards. */
interface FilmGear {
    fun style(style: ClipStyle, words: ClipWords)
    fun pulse(pulse: FilmPulse?)
    /** The window of the frame goes into [file] from the beginning of the song to [lengthMs]; [songUs]: see [ClipEar.songUs]. [onEnd]: how long it is; null: nothing came of it. */
    fun film(file: File, lengthMs: Long, songUs: (Long) -> Long?, onEnd: (OwnMedia?) -> Unit)
    /** Enough: what is filmed is kept. */
    fun cut()
    /** The video in the window; null: the camera again. */
    fun show(own: OwnMedia?, shift: Shift = Shift())
    /** False: another app is in front. */
    fun seen(on: Boolean) = Unit
    fun release()
}

/** Everything here happens on its own thread, that of the graphics processor. */
internal class FilmStage(private val context: Context) : FilmGear {
    private val thread = HandlerThread("film-stage", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val hand = Handler(thread.looper)
    private var gl: Gl? = null
    private var painter: ClipPainter? = null
    private var art: ClipArt? = null
    private var style: ClipStyle? = null
    private var pulse: FilmPulse? = null
    private var screen: EGLSurface? = null
    private var width = 0
    private var part = ClipSight.WHOLE
    private var height = 0
    private var begun = SystemClock.uptimeMillis()
    private val beat = FrameBeat()
    private var gone = false

    private class Camera(val texture: Int, val picture: SurfaceTexture, val surface: Surface, val width: Int, val height: Int) { val matrix = FloatArray(16); var came = false }
    private var camera: Camera? = null
    /** how far the phone is turned, counter-clockwise */
    private var turned = 0

    private var film: OwnFrames? = null
    private var own: Pair<OwnMedia, Shift>? = null
    private var photo: Int? = null
    /** the place of the song at the last drawing, where it began to go, and how late the video was since then; for the log */
    private var wasMs = 0L
    private var wentMs = -1L
    private var worstMs = 0L

    private class Take(val file: File, val lengthMs: Long, val songUs: (Long) -> Long?, val onEnd: (OwnMedia?) -> Unit, val out: Mp4Writer, val encoder: PictureEncoder, val target: EGLSurface, val width: Int, val height: Int) {
        var lastUs = -1L
        /** how late the pictures come after the moment they were taken, for the log */
        var lateMs = 0L
        /** the place of the first picture in the song */
        var firstUs = 0L
        /** how long the drawing took the thread, on the screen and into the file: with more than a picture lasts the camera's pictures are lost */
        var busyNs = 0L
        var worstNs = 0L
        fun busy(from: Long) { val ns = System.nanoTime() - from; busyNs += ns; worstNs = maxOf(worstNs, ns) }
    }
    private var take: Take? = null

    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            if (gone) return
            Choreographer.getInstance().postFrameCallback(this)
            if (beat.vsync(ns / 1_000_000)) frame()
        }
    }
    private val timer = object : Runnable {
        override fun run() {
            if (gone) return
            val now = System.nanoTime() / 1_000_000
            if (beat.timer(now)) frame()
            hand.postDelayed(this, beat.nextMs(now))
        }
    }

    private fun frame() {
        val from = System.nanoTime()
        try { draw() } catch (e: Exception) { DebugLog.w(ClipMaker.TAG, "кадр на экран не вышел: ${e.message}") }
        take?.busy(from)
    }

    init { on { gl = Gl(); Choreographer.getInstance().postFrameCallback(tick); hand.postDelayed(timer, FrameBeat.SILENT_MS) } }

    override fun seen(on: Boolean) { beat.seen = on }

    private fun on(what: () -> Unit) {
        hand.post { if (!gone) try { what() } catch (e: Exception) { DebugLog.e(ClipMaker.TAG, "съёмка: ${e.javaClass.simpleName} ${e.message}", e) } }
    }

    override fun style(style: ClipStyle, words: ClipWords) = on {
        if (style.scene.look == this.style?.scene?.look && style.scene.theme == this.style?.scene?.theme && style.scene.words == this.style?.scene?.words && style.scene.mine == this.style?.scene?.mine) return@on
        painter?.release(); art?.release()
        val a = ClipArt(context, style, words)
        art = a
        painter = ClipPainter(a)
        this.style = style
    }

    override fun pulse(pulse: FilmPulse?) = on { this.pulse = pulse }

    /** The place on the screen; [surface] null: it is gone, [done] when nothing draws there any more. */
    fun screen(surface: Surface?, width: Int, height: Int, done: () -> Unit = {}) {
        hand.post {
            if (!gone) try {
                screen?.let { gl?.drop(it) }
                screen = surface?.let { gl?.surface(it) }?.also { gl?.current(it); gl?.hurry() }
                this.width = width; this.height = height
            } catch (e: Exception) { DebugLog.w(ClipMaker.TAG, "экран съёмки: ${e.message}") }
            done()
        }
    }

    /** What of the frame is seen on the screen; the file has all of it. */
    fun part(part: Area) = on { this.part = part }

    /** A place for the pictures of the camera, [width] by [height] as its sensor gives them; [ready] comes on another thread. */
    fun camera(width: Int, height: Int, ready: (Surface) -> Unit) = on {
        val id = Gl.texture(Gl.OUTSIDE)
        val picture = SurfaceTexture(id).apply { setDefaultBufferSize(width, height) }
        val c = Camera(id, picture, Surface(picture), width, height)
        picture.setOnFrameAvailableListener({ if (!gone && camera === c) came(c) }, hand)
        camera = c
        ready(c.surface)
    }

    /** The camera has let its place go. */
    fun cameraGone(surface: Surface) = hand.post {
        val c = camera?.takeIf { it.surface === surface }
        if (c != null) camera = null
        surface.release()
        c?.picture?.release()
    }

    fun turned(degrees: Int) = on { turned = degrees }

    /** The camera's own mark says how to bring its picture upright on a phone held upright; the rest is the turn of the phone. */
    private fun seen(c: Camera, window: Area): OwnPicture {
        val aside = turned % 180 != 0
        val upright = minOf(c.width, c.height) to maxOf(c.width, c.height)
        val part = VideoFit.part(if (aside) upright.second else upright.first, if (aside) upright.first else upright.second, window)
        return OwnPicture(c.texture, outside = true, c.matrix, degrees = (360 - turned) % 360, part = part)
    }

    private fun came(c: Camera) {
        c.picture.updateTexImage()
        c.picture.getTransformMatrix(c.matrix)
        c.came = true
        val t = take ?: return
        val g = gl ?: return
        val now = System.nanoTime()
        val taken = FilmClock.toMono(c.picture.timestamp, now, SystemClock.elapsedRealtimeNanos())
        val us = t.songUs(taken) ?: return
        if (us >= t.lengthMs * 1000) return finish()
        // half a frame early is still the first one
        if (us < -FRAME_US / 2 || us <= t.lastUs) return
        val window = style?.scene?.window ?: return
        t.lateMs = (now - taken) / 1_000_000
        try {
            g.current(t.target)
            painter?.draw(seen(c, window), t.width, t.height)
            if (t.lastUs < 0) t.firstUs = us
            val at = if (t.lastUs < 0) 0 else us
            g.time(t.target, at * 1000)
            g.show(t.target)
            t.lastUs = at
            t.encoder.drain()
        } catch (e: Exception) {
            DebugLog.e(ClipMaker.TAG, "кадр не записан: ${e.message}")
            finish()
        } finally {
            g.current(screen)
            t.busy(now)
        }
    }

    override fun film(file: File, lengthMs: Long, songUs: (Long) -> Long?, onEnd: (OwnMedia?) -> Unit) = on {
        take?.let { finish() }
        val wide = style?.scene?.look == ClipLook.WIDE
        val w = if (wide) 1280 else 720
        val h = if (wide) 736 else 1248
        val out = Mp4Writer(file, null)
        var encoder: PictureEncoder? = null
        try {
            val e = PictureEncoder(out, ClipCost.rawBits(lengthMs), w, h).also { encoder = it }
            take = Take(file, lengthMs, songUs, onEnd, out, e, gl!!.surface(e.surface), w, h)
        } catch (e: Exception) {
            encoder?.release()
            out.drop()
            file.delete()
            DebugLog.e(ClipMaker.TAG, "съёмка не началась: ${e.message}")
            onEnd(null)
        }
    }

    override fun cut() = on { finish() }

    private fun finish() {
        val t = take ?: return
        take = null
        val ms = (t.lastUs + FRAME_US) / 1000
        var whole = false
        try {
            if (t.lastUs > 0) { t.encoder.drain(end = true); t.out.end(); whole = true }
        } catch (e: Exception) {
            DebugLog.e(ClipMaker.TAG, "съёмка не закончена: ${e.message}")
        }
        gl?.drop(t.target)
        gl?.current(screen)
        t.encoder.release()
        t.out.drop()
        if (!whole) t.file.delete()
        DebugLog.i(ClipMaker.TAG, "снято: ${if (whole) "$ms мс, ${t.out.frames} кадров, первый на ${t.firstUs / 1000} мс песни, кадр приходит через ${t.lateMs} мс, рисование занято на ${t.busyNs / 10_000 / ms.coerceAtLeast(1)} %, самое долгое ${t.worstNs / 1_000_000} мс" else "ничего"}")
        t.onEnd(if (whole) OwnMedia(android.net.Uri.fromFile(t.file), photo = false, t.width, t.height, durationMs = ms) else null)
    }

    override fun show(own: OwnMedia?, shift: Shift) = on {
        film?.release()
        film = null
        photo = null
        this.own = own?.let { it to shift }
        if (own == null) return@on
        if (own.photo) photo = OwnMedia.picture(context, own.uri, 1280)?.first?.let { b -> Gl.texture(b).also { b.recycle() } }
        else film = OwnFrames(context, own)
    }

    private fun draw() {
        val g = gl ?: return
        val s = screen ?: return
        val p = painter ?: return
        val scene = style?.scene ?: return
        val ms = pulse?.songMs?.invoke() ?: -1
        val frame = (ms * SoundMotion.FPS / 1000).toInt()
        val level = if (ms < 0) 0f else pulse?.level?.invoke(ms) ?: 0f
        val motion = pulse?.motion?.invoke()
        val bars = motion?.takeIf { ms >= 0 }?.bars(frame)?.let { b -> FloatArray(b.size) { b[it] * level } } ?: STILL
        val bass = if (ms < 0) 0f else (motion?.bass(frame) ?: 0f) * level
        val window = scene.window
        val mine = own
        val picture = when {
            window == null -> null
            mine != null -> {
                val part = VideoFit.part(mine.first.width, mine.first.height, window, mine.second)
                photo?.let { OwnPicture(it, outside = false, part = part) } ?: film?.at(ms.coerceAtLeast(0) * 1000, part) { !gone }
            }
            else -> camera?.takeIf { it.came }?.let { seen(it, window) }
        }
        g.current(s)
        // all of the frame as big as its seen part fills the screen: what is over the edges is not drawn
        val wide = width * ClipScene.WIDTH / part.width
        val high = height * ClipScene.HEIGHT / part.height
        // what is seen while it is filmed is what will be in the video
        val seconds = if (scene.theme.festive && pulse != null) ms / 1000f else (SystemClock.uptimeMillis() - begun) / 1000f
        p.draw(scene.at(seconds, bars, bass, pulse?.sung?.invoke()?.at(ms).orEmpty(), (motion?.nod(frame) ?: 0f) * level, (motion?.nod(frame - SoundMotion.LATE) ?: 0f) * level), picture, (-part.left * wide / ClipScene.WIDTH).roundToInt(), ((part.bottom - ClipScene.HEIGHT) * high / ClipScene.HEIGHT).roundToInt(), wide.roundToInt(), high.roundToInt())
        if (!g.show(s)) screen = null
        film?.let { late(ms, it.shownUs / 1000) }
    }

    /** Once for every beginning: how far the picture of the own video was behind the sound in its first second. */
    private fun late(ms: Long, shownMs: Long) {
        if (ms < wasMs || ms > wasMs + 1_000) { wentMs = -1; worstMs = 0 }
        else if (ms > wasMs && wentMs != DONE) {
            if (wentMs < 0) wentMs = wasMs
            worstMs = maxOf(worstMs, (pulse?.songMs?.invoke() ?: ms) - shownMs)
            if (ms - wentMs >= 1_000) { DebugLog.i(ClipMaker.TAG, "видео с $wentMs мс: в первую секунду отстаёт от звука не больше чем на $worstMs мс"); wentMs = DONE }
        }
        wasMs = ms
    }

    override fun release() {
        hand.post {
            if (take != null) finish()
            gone = true
            film?.release()
            painter?.release()
            art?.release()
            camera?.let { it.surface.release(); it.picture.release() }
            screen?.let { gl?.drop(it) }
            gl?.release()
            thread.quitSafely()
        }
    }

    private companion object {
        /** it has been told */
        const val DONE = Long.MAX_VALUE
        const val FRAME_US = 33_333L
        val STILL = FloatArray(SoundMotion.BARS)
    }
}
