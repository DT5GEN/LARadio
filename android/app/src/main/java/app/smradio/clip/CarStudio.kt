package app.smradio.clip

import android.graphics.Bitmap
import android.net.Uri
import app.smradio.debug.DebugLog
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CarProblem { /** the picture is not read */ PHOTO, /** nothing here to cut with */ MODEL, /** no car is found in it */ NOTHING, /** there are six, or no room on the phone */ FULL }

/** The page where the listener's own car is made. */
data class CarUi(
    val step: Step = Step.SOURCE,
    /** how much of the model has come; null: it is here, or nobody knows */
    val percent: Int? = null,
    val photo: Bitmap? = null,
    val things: List<CutMask> = emptyList(),
    /** what is put right by the finger */
    val mask: CutMask? = null,
    /** changes with every stroke */
    val strokes: Int = 0,
    val undoes: Boolean = false,
    /** the car as it will be kept, or one that is kept already */
    val car: MyCar? = null,
    val picture: Bitmap? = null,
    val problem: CarProblem? = null,
) {
    enum class Step { SOURCE, /** what cuts is being brought */ LOAD, CUT, /** which of them */ PICK, EDGE, /** its number and its wheels */ MARKS }
    val busy: Boolean get() = step == Step.LOAD || step == Step.CUT
    /** a photo with a background can be cut in another place */
    val another: Boolean get() = step == Step.EDGE && things.isNotEmpty()
}

/**
 * From a photo to a car in a look (D-263): it is cut out on the phone, put right by the finger, its number is covered.
 * The photo is only in memory and goes with the page.
 */
class CarStudio(
    private val shelf: CarShelf, private val cutter: CarCutter, private val read: (Uri) -> Bitmap?,
    private val scope: CoroutineScope, private val io: CoroutineDispatcher, private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<CarUi?>(null)
    /** null: the page is closed */
    val state: StateFlow<CarUi?> = _state.asStateFlow()
    private var job: Job? = null
    private var brush: CutBrush? = null
    private var ground = ClipTheme.SUNSET

    private fun set(f: (CarUi) -> CarUi) = _state.update { it?.let(f) }

    /** For a new car that will stand in the look [ground]. */
    fun open(ground: ClipTheme) {
        this.ground = ground
        _state.value = CarUi(problem = if (shelf.cars.value.full) CarProblem.FULL else null)
    }

    /** The number and the wheels of a car that is kept. */
    fun marks(car: MyCar) {
        _state.value = CarUi(CarUi.Step.MARKS, car = car)
        job = scope.launch { val p = withContext(io) { shelf.picture(car.id) }; if (p == null) close() else set { it.copy(picture = p) } }
    }

    fun close() { job?.cancel(); brush = null; _state.value = null }

    /** One step back; false: the page is closed. */
    fun back(): Boolean {
        val s = _state.value ?: return false
        when (s.step) {
            CarUi.Step.SOURCE -> close()
            CarUi.Step.MARKS -> if (s.photo == null) close() else set { it.copy(step = CarUi.Step.EDGE, car = null, picture = null, problem = null) }
            else -> { job?.cancel(); brush = null; _state.value = CarUi() }
        }
        return _state.value != null
    }

    fun photo(uri: Uri) {
        if (_state.value?.problem == CarProblem.FULL) return
        job?.cancel()
        job = scope.launch {
            _state.value = CarUi(CarUi.Step.CUT)
            val begun = System.nanoTime()
            val photo = withContext(io) { read(uri) } ?: return@launch failed(CarProblem.PHOTO)
            val ready = withContext(io) { CarPhoto.cut(photo)?.whole() }
            if (ready?.box != null) { DebugLog.i(TAG, "своя машина: картинка ${photo.width}×${photo.height} уже без фона"); set { it.copy(photo = photo) }; return@launch edge(ready) }
            try {
                if (!withContext(io) { set { it.copy(step = CarUi.Step.LOAD) }; cutter.ready { p -> set { it.copy(percent = p) } } }) { DebugLog.w(TAG, "вырезать нечем: нет сервисов Google или модели"); return@launch failed(CarProblem.MODEL) }
                set { it.copy(step = CarUi.Step.CUT, percent = null) }
                val cut = System.nanoTime()
                val all = withContext(io) { cutter.things(photo).map(CutMask::whole).filter { it.box != null }.sortedByDescending { it.count } }
                val far = all.filter { it.count >= (all.first().count * OTHER) }
                DebugLog.i(TAG, "фото ${photo.width}×${photo.height}: предметов ${all.size}, заметных ${far.size}, вырезано за ${(System.nanoTime() - cut) / 1_000_000} мс, всего ${(System.nanoTime() - begun) / 1_000_000} мс")
                set { it.copy(photo = photo, things = far) }
                when (far.size) { 0 -> set { it.copy(step = CarUi.Step.PICK, problem = CarProblem.NOTHING) }; 1 -> edge(far.single()); else -> set { it.copy(step = CarUi.Step.PICK) } }
            } catch (e: Exception) {
                if (!isActive) throw e
                DebugLog.w(TAG, "машина не вырезана: ${e.javaClass.simpleName} ${e.message}")
                failed(CarProblem.MODEL)
            }
        }
    }

    private fun failed(why: CarProblem) { _state.value = CarUi(problem = why) }

    private fun edge(mask: CutMask) {
        val own = CutMask(mask.width, mask.height, mask.points.copyOf())
        brush = CutBrush(own)
        set { it.copy(step = CarUi.Step.EDGE, mask = own, strokes = it.strokes + 1, undoes = false, problem = null) }
    }

    /** Another car in the same photo. */
    fun another() = set { it.copy(step = CarUi.Step.PICK, problem = null) }

    /** This car, by a place in the photo. What was not found in the whole photo is looked for around the finger. */
    fun pick(x: Float, y: Float) {
        val s = _state.value?.takeIf { it.step == CarUi.Step.PICK } ?: return
        val photo = s.photo ?: return
        s.things.filter { it.has(x.toInt(), y.toInt()) }.minByOrNull { it.count }?.let { return edge(it) }
        set { it.copy(step = CarUi.Step.CUT, problem = null) }
        job = scope.launch {
            try {
                val found = withContext(io) { near(photo, x.toInt(), y.toInt()) }
                DebugLog.i(TAG, "машина по касанию: ${if (found == null) "не нашлась" else "нашлась"}")
                if (found == null) set { it.copy(step = CarUi.Step.PICK, problem = CarProblem.NOTHING) }
                else { set { it.copy(things = it.things + found) }; edge(found) }
            } catch (e: Exception) {
                if (!isActive) throw e
                DebugLog.w(TAG, "машина по касанию не вырезана: ${e.message}")
                set { it.copy(step = CarUi.Step.PICK, problem = CarProblem.NOTHING) }
            }
        }
    }

    private suspend fun near(photo: Bitmap, x: Int, y: Int): CutMask? {
        var box = around(photo, x, y, photo.width * 0.42f, photo.width * 0.3f)
        var best: CutMask? = null
        repeat(LOOKS) {
            val part = Bitmap.createBitmap(photo, box.left, box.top, box.width, box.height)
            val small = cutter.things(part).map(CutMask::whole).filter { it.has(x - box.left, y - box.top) }.minByOrNull { it.count } ?: return best
            val b = small.box ?: return best
            best = CutMask(photo.width, photo.height).also { m -> for (row in 0 until box.height) small.points.copyInto(m.points, (box.top + row) * m.width + box.left, row * box.width, (row + 1) * box.width) }
            // it goes on beyond what was looked at
            val more = b.left < EDGE && box.left > 0 || b.top < EDGE && box.top > 0 || b.right > box.width - EDGE && box.right < photo.width || b.bottom > box.height - EDGE && box.bottom < photo.height
            if (!more) return best
            box = around(photo, box.left + (b.left + b.right) / 2, box.top + (b.top + b.bottom) / 2, box.width * 1.5f, box.height * 1.5f)
        }
        return best
    }

    private fun around(photo: Bitmap, x: Int, y: Int, wide: Float, high: Float): CutMask.Box {
        val w = wide.roundToInt().coerceIn(1, photo.width)
        val h = high.roundToInt().coerceIn(1, photo.height)
        val l = (x - w / 2).coerceIn(0, photo.width - w)
        val t = (y - h / 2).coerceIn(0, photo.height - h)
        return CutMask.Box(l, t, l + w, t + h)
    }

    fun begin() { brush?.begin() }
    /** What of the mask has changed. */
    fun stroke(x0: Float, y0: Float, x1: Float, y1: Float, half: Float, back: Boolean): CutMask.Box? = brush?.stroke(x0, y0, x1, y1, half, back)
    fun end() { val b = brush ?: return; b.end(); set { it.copy(undoes = b.undoes) } }
    fun undo() { val b = brush ?: return; b.undo(); set { it.copy(undoes = b.undoes, strokes = it.strokes + 1) } }

    /** The edge is right: the car is made. */
    fun cut() {
        val s = _state.value?.takeIf { it.step == CarUi.Step.EDGE } ?: return
        val photo = s.photo ?: return
        val mask = s.mask ?: return
        if (job?.isActive == true) return
        job = scope.launch {
            // what the finger has cut off is not the car any more
            val made = withContext(io) { mask.biggest().let { CarPhoto.make(photo, it, "car-${clock()}", ground) } }
            if (made == null) set { it.copy(problem = CarProblem.NOTHING) } else set { it.copy(step = CarUi.Step.MARKS, car = made.first, picture = made.second, problem = null) }
        }
    }

    /** The wheel [i] stands here, a place in the picture. */
    fun foot(i: Int, x: Float, y: Float) = car { it.copy(feet = it.feet.mapIndexed { n, f -> if (n == i) Spot(x, y) else f }) }
    /** A car seen from its corner stands on three wheels, from its side on two; the one at the end comes and goes. */
    fun third() = car { c ->
        if (c.feet.size > 2) return@car c.copy(feet = c.feet - (c.feet.minBy { it.y }))
        val (l, r) = c.feet.sortedBy { it.x }
        // where there is more of the car beyond the wheel
        val x = if (l.x > c.wide - r.x) l.x / 3 else r.x + (c.wide - r.x) * 2 / 3
        c.copy(feet = c.feet + Spot(x, minOf(l.y, r.y) - c.high * 0.12f))
    }
    fun plate(on: Boolean) = car { it.copy(plate = if (on) MyCar.plate(it.wide, it.high) else null) }
    /** One corner of the plate, or all of it with [i] null. */
    fun plate(i: Int?, dx: Float, dy: Float) = car { c ->
        val now = c.plate ?: return@car c
        // it stays in the picture
        val x = dx.coerceIn(-now.minOf { it.x }, c.wide - now.maxOf { it.x }).takeIf { i == null } ?: dx
        val y = dy.coerceIn(-now.minOf { it.y }, c.high - now.maxOf { it.y }).takeIf { i == null } ?: dy
        c.copy(plate = now.mapIndexed { n, p -> if (i == null || n == i) Spot((p.x + x).coerceIn(0f, c.wide.toFloat()), (p.y + y).coerceIn(0f, c.high.toFloat())) else p })
    }
    private fun car(f: (MyCar) -> MyCar) = set { s -> s.copy(car = s.car?.let { f(it).sound() }) }

    /** It is kept; [then]: the page is closed. */
    fun done(then: () -> Unit) {
        val s = _state.value?.takeIf { it.step == CarUi.Step.MARKS } ?: return
        val car = s.car ?: return
        val picture = s.picture ?: return
        if (job?.isActive == true) return
        job = scope.launch {
            val old = shelf.cars.value.cars.any { it.id == car.id }
            val ok = withContext(io) { if (old) { shelf.set(shelf.cars.value.with(car)); shelf.keep(); true } else shelf.add(car, picture) }
            DebugLog.i(TAG, "своя машина ${if (ok) "сохранена" else "не сохранена"}: ${car.wide}×${car.high}, номер ${if (car.plate == null) "открыт" else "закрыт"}, всего ${shelf.cars.value.cars.size}")
            if (!ok) set { it.copy(problem = CarProblem.FULL) } else { brush = null; _state.value = null; then() }
        }
    }

    private companion object {
        const val TAG = ClipMaker.TAG
        /** a thing much smaller than the biggest one is not asked about */
        const val OTHER = 0.15f
        const val EDGE = 4
        const val LOOKS = 3
    }
}

/** What there is where nothing can be kept: in the tests of other things. */
internal object NoCars : CarShelf, CarCutter {
    override val cars = MutableStateFlow(MyCars())
    override fun set(cars: MyCars) = Unit
    override fun keep() = Unit
    override fun add(car: MyCar, picture: Bitmap) = false
    override fun delete(id: String) = Unit
    override fun picture(id: String): Bitmap? = null
    override suspend fun ready(onPart: (Int) -> Unit) = false
    override suspend fun things(photo: Bitmap): List<CutMask> = emptyList()
}
