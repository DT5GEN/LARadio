package app.smradio.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import app.smradio.R
import app.smradio.clip.CarArt
import app.smradio.clip.CarPlace
import app.smradio.clip.CarProblem
import app.smradio.clip.CarStore
import app.smradio.clip.CarStudio
import app.smradio.clip.CarUi
import app.smradio.clip.CutMask
import app.smradio.clip.MyCar
import app.smradio.clip.Spot
import java.io.File
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The listener's own cars under the dial of the looks: which one, how it stands, what is behind it (D-263). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OwnCar(ui: SendUi, vm: SendViewModel) {
    var asked by remember { mutableStateOf<String?>(null) }
    if (ui.cars.cars.isNotEmpty()) Chips {
        ui.cars.cars.forEachIndexed { i, car ->
            val name = stringResource(R.string.car_say, i + 1)
            val shape = RoundedCornerShape(8.dp)
            val small = small(car)
            val chosen = car.id == ui.cars.now?.id
            Box(
                Modifier.size(78.dp, 52.dp).clip(shape).border(if (chosen || car.id == asked) 2.dp else 1.dp, if (car.id == asked) Sand else if (chosen) Lit else Line, shape)
                    .combinedClickable(onLongClickLabel = stringResource(R.string.car_delete), onLongClick = { asked = car.id }) { asked = null; vm.chooseCar(car.id) }
                    .semantics { contentDescription = name }.padding(4.dp),
                contentAlignment = Alignment.Center,
            ) { small?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) } }
        }
    }
    asked?.let { id ->
        Said(stringResource(R.string.car_say, ui.cars.cars.indexOfFirst { it.id == id } + 1) + ". " + stringResource(R.string.car_delete_ask), warn = true)
        Chips {
            FilterChip(stringResource(R.string.car_delete), true, Sand) { asked = null; vm.deleteCar(id) }
            FilterChip(stringResource(R.string.update_cancel), false, Lit) { asked = null }
        }
    }
    WindowButton(stringResource(R.string.car_add), ui.cars.cars.isEmpty(), vm::addCar)
    Chips { for (g in MyCar.GROUNDS) FilterChip(stringResource(THEMES.getValue(g)), ui.scene.theme == g, Lit) { vm.ground(g) } }
    val car = ui.mine ?: return
    val sizes = CarPlace.sizes(car, ui.scene.look, ui.scene.above)
    Level(stringResource(R.string.car_size), car.size.coerceIn(sizes), sizes, CAR_SIZE, onLevel = vm::sizeCar)
    Level(stringResource(R.string.car_tilt), car.tilt, -MyCar.MOST_TILT..MyCar.MOST_TILT, CAR_TILT, notch = 0f, onLevel = vm::tiltCar)
    Chips {
        FilterChip(stringResource(R.string.car_mirror), car.mirrored, Lit, vm::mirrorCar)
        FilterChip(stringResource(R.string.car_marks_open), false, Sand, vm::markCar)
    }
}

@Composable
private fun small(car: MyCar): Bitmap? {
    val context = LocalContext.current
    return produceState<Bitmap?>(null, car.id, car.plate) { value = withContext(Dispatchers.IO) { CarStore.picture(context, car.id)?.let { CarArt.small(it, car, 220) } } }.value
}

/** A slider lying on its side; at [notch] it holds a little. */
@Composable
private fun Level(name: String, value: Float, range: ClosedFloatingPointRange<Float>, tag: String, notch: Float? = null, onLevel: (Float) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val told by rememberUpdatedState(onLevel)
    val now by rememberUpdatedState(range)
    val wide = range.endInclusive - range.start
    Text(name, color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(0.34f))
    Canvas(
        Modifier.weight(0.66f).height(44.dp).testTag(tag)
            .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo(value, range); setProgress { told(it.coerceIn(range)); true } }
            .pointerInput(Unit) {
                val edge = 10.dp.toPx()
                fun at(x: Float): Float {
                    val v = now.start + ((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f) * (now.endInclusive - now.start)
                    return if (notch != null && kotlin.math.abs(v - notch) < (now.endInclusive - now.start) * 0.04f) notch else v
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    told(at(down.position.x))
                    horizontalDrag(down.id) { it.consume(); told(at(it.position.x)) }
                }
            },
    ) {
        val edge = 10.dp.toPx()
        val y = size.height / 2
        val x = edge + (size.width - 2 * edge) * if (wide <= 0f) 0f else ((value - range.start) / wide).coerceIn(0f, 1f)
        drawRoundRect(Dim, Offset(edge, y - 2.dp.toPx()), Size(size.width - 2 * edge, 4.dp.toPx()), CornerRadius(2.dp.toPx()))
        notch?.let { n -> val at = edge + (size.width - 2 * edge) * (n - range.start) / wide; drawRect(Dim, Offset(at - 1.dp.toPx(), y - 8.dp.toPx()), Size(2.dp.toPx(), 16.dp.toPx())) }
        drawCircle(Lit, 9.dp.toPx(), Offset(x, y))
    }
}

/** The page over the window "send" where a car is made; false: it is closed. */
@Composable
internal fun CarPages(vm: SendViewModel): Boolean {
    val ui = vm.studio.state.collectAsState().value ?: return false
    CarPage(ui, vm.studio, vm::back, vm::carDone)
    return true
}

@Composable
internal fun CarPage(ui: CarUi, studio: CarStudio, back: () -> Unit, done: () -> Unit) {
    var erases by rememberSaveable { mutableStateOf(true) }
    val photo: (@Composable (Modifier) -> Unit)? = when (ui.step) {
        CarUi.Step.PICK -> { m -> Pick(ui, studio, m) }
        CarUi.Step.EDGE -> { m -> Edge(ui, studio, erases, m) }
        CarUi.Step.MARKS -> { m -> Marks(ui, studio, m) }
        else -> null
    }
    // on its side the photo has the height for itself
    if (photo != null && isLandscape()) {
        BackHandler(onBack = back)
        BothSides(picture = { photo(Modifier.fillMaxSize()) }, modifier = Modifier.keepTaps()) {
            SideColumn({ CarTop(back) }, foot = { CarNext(ui, studio, done) }) { CarHint(ui); CarTools(ui, studio, erases) { erases = it }; CarTrouble(ui) }
        }
    } else Over(back) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CarTop(back)
            when (ui.step) {
                CarUi.Step.SOURCE -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Source(ui, studio) }
                CarUi.Step.LOAD, CarUi.Step.CUT -> Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.car_cutting), color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    if (ui.percent != null) { Said(stringResource(R.string.car_loading, ui.percent)); LinearProgressIndicator({ ui.percent / 100f }, Modifier.fillMaxWidth(), color = Lit, trackColor = Panel2) }
                    Said(stringResource(R.string.car_private))
                }
                else -> { CarHint(ui); photo?.invoke(Modifier.weight(1f).fillMaxWidth()); CarTools(ui, studio, erases) { erases = it }; CarNext(ui, studio, done) }
            }
            CarTrouble(ui)
        }
    }
}

@Composable
private fun CarTop(back: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    WindowWord(stringResource(R.string.back_caps), back)
    Text(stringResource(R.string.clip_own_car), color = TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(end = 12.dp))
}

/** What the finger is to do with the photo. */
@Composable
private fun CarHint(ui: CarUi) = Said(when (ui.step) {
    CarUi.Step.PICK -> stringResource(R.string.car_pick)
    CarUi.Step.EDGE -> stringResource(R.string.car_edge)
    else -> stringResource(R.string.car_marks) + if (ui.car?.plate != null) " " + stringResource(R.string.car_plate_hint) else ""
})

@Composable
private fun CarTools(ui: CarUi, studio: CarStudio, erases: Boolean, onErases: (Boolean) -> Unit) {
    if (ui.step == CarUi.Step.EDGE) Chips {
        FilterChip(stringResource(R.string.car_erase), erases, Lit) { onErases(true) }
        FilterChip(stringResource(R.string.car_restore), !erases, Lit) { onErases(false) }
        if (ui.undoes) FilterChip(stringResource(R.string.car_undo), false, Sand, studio::undo)
        if (ui.another) FilterChip(stringResource(R.string.car_other), false, Sand, studio::another)
    }
    if (ui.step == CarUi.Step.MARKS) Chips {
        FilterChip((if (ui.car?.plate != null) "✓ " else "") + stringResource(R.string.car_plate), ui.car?.plate != null, Lit) { studio.plate(ui.car?.plate == null) }
        val third = (ui.car?.feet?.size ?: 2) > 2
        FilterChip((if (third) "✓ " else "") + stringResource(R.string.car_third), third, Lit, studio::third)
    }
}

@Composable
private fun CarNext(ui: CarUi, studio: CarStudio, done: () -> Unit) {
    if (ui.step == CarUi.Step.EDGE) WindowButton(stringResource(R.string.car_next), true, studio::cut)
    if (ui.step == CarUi.Step.MARKS) WindowButton(stringResource(R.string.film_ready), true, done)
}

@Composable
private fun CarTrouble(ui: CarUi) {
    ui.problem?.let { Said(stringResource(when (it) { CarProblem.PHOTO -> R.string.car_no_photo; CarProblem.MODEL -> R.string.car_no_model; CarProblem.NOTHING -> R.string.car_nothing; CarProblem.FULL -> R.string.car_full }), warn = true) }
}

@Composable
private fun Source(ui: CarUi, studio: CarStudio) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(studio::photo) }
    val png = rememberLauncherForActivityResult(OpenDocument()) { it?.let(studio::photo) }
    val shot = remember { shotFile(context) }
    val take = rememberLauncherForActivityResult(TakePicture()) { if (it) studio.photo(shotUri(context, shot)) else shot.delete() }
    val denied = stringResource(R.string.film_no_camera)
    fun take() = try { shot.parentFile?.mkdirs(); take.launch(shotUri(context, shot)) } catch (_: Exception) { Toast.makeText(context, denied, Toast.LENGTH_LONG).show() }
    val may = rememberLauncherForActivityResult(RequestPermission()) { if (it) take() else Toast.makeText(context, denied, Toast.LENGTH_LONG).show() }
    Said(stringResource(R.string.car_private))
    if (ui.problem == CarProblem.FULL) return
    WindowButton(stringResource(R.string.car_gallery), true) { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    if (remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }) WindowButton(stringResource(R.string.car_camera), false) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) take() else may.launch(Manifest.permission.CAMERA)
    }
    WindowButton(stringResource(R.string.car_png), false) { png.launch(arrayOf("image/png", "image/webp")) }
}

/** One place for what the camera gives: it is thrown away as soon as it is read. */
internal fun shotFile(context: Context) = File(context.cacheDir, "share/car-photo.jpg")
private fun shotUri(context: Context, file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".logs", file)

/** Where a picture lies in a place, and how much bigger it was made by two fingers. */
private class Sight(val wide: Int, val high: Int) {
    var room by mutableStateOf(IntSize.Zero)
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    private val fit: Float get() = if (room == IntSize.Zero) 1f else minOf(room.width / wide.toFloat(), room.height / high.toFloat())
    /** points of the screen in a point of the picture */
    val scale: Float get() = fit * zoom
    val left: Float get() = (room.width - wide * scale) / 2 + pan.x
    val top: Float get() = (room.height - high * scale) / 2 + pan.y
    fun of(p: Offset) = Offset((p.x - left) / scale, (p.y - top) / scale)

    fun by(move: Offset, times: Float, around: Offset) {
        val under = of(around)
        zoom = (zoom * times).coerceIn(1f, 6f)
        val mx = ((wide * scale - room.width) / 2).coerceAtLeast(0f)
        val my = ((high * scale - room.height) / 2).coerceAtLeast(0f)
        // what is under the fingers stays there
        val now = Offset(left + under.x * scale, top + under.y * scale)
        pan = (pan + move + around - now).let { Offset(it.x.coerceIn(-mx, mx), it.y.coerceIn(-my, my)) }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.inSight(s: Sight, what: android.graphics.Canvas.() -> Unit) {
    s.room = IntSize(size.width.toInt(), size.height.toInt())
    withTransform({ translate(s.left, s.top); scale(s.scale, s.scale, Offset.Zero) }) { drawIntoCanvas { it.nativeCanvas.what() } }
}

private val PAINT = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
/** what is not the car */
private const val VEIL = 0xD0101010.toInt()

@Composable
private fun Pick(ui: CarUi, studio: CarStudio, modifier: Modifier) {
    val photo = ui.photo ?: return Box(modifier)
    val sight = remember(photo) { Sight(photo.width, photo.height) }
    val veil = remember(ui.things) { Veil(photo.width, photo.height).apply { all { x, y -> if (ui.things.any { it.has(x, y) }) 0 else 0x90101010.toInt() } } }
    Canvas(modifier.clipToBounds().testTag(CAR_PICK).pointerInput(photo) { detectTapGestures { p -> sight.of(p).let { studio.pick(it.x, it.y) } } }) {
        inSight(sight) { drawBitmap(photo, 0f, 0f, PAINT); veil.draw(this) }
    }
}

/** What lies over a photo, twice as rough as it. */
private class Veil(private val wide: Int, private val high: Int) {
    val bitmap = createBitmap((wide + 1) / 2, (high + 1) / 2)
    inline fun all(color: (Int, Int) -> Int) = part(CutMask.Box(0, 0, wide, high), color)
    inline fun part(box: CutMask.Box, color: (Int, Int) -> Int) {
        val l = box.left / 2; val t = box.top / 2; val w = minOf(bitmap.width, box.right / 2 + 1) - l; val h = minOf(bitmap.height, box.bottom / 2 + 1) - t
        if (w <= 0 || h <= 0) return
        val all = IntArray(w * h) { color(minOf(wide - 1, (l + it % w) * 2), minOf(high - 1, (t + it / w) * 2)) }
        bitmap.setPixels(all, 0, w, l, t, w, h)
    }
    fun draw(c: android.graphics.Canvas) = c.drawBitmap(bitmap, null, android.graphics.RectF(0f, 0f, bitmap.width * 2f, bitmap.height * 2f), PAINT)
}

/** One finger wipes, two make the photo bigger and move it. */
@Composable
private fun Edge(ui: CarUi, studio: CarStudio, erases: Boolean, modifier: Modifier) {
    val photo = ui.photo ?: return Box(modifier)
    val mask = ui.mask ?: return Box(modifier)
    val sight = remember(photo) { Sight(photo.width, photo.height) }
    val back by rememberUpdatedState(!erases)
    val veil = remember(mask) { Veil(mask.width, mask.height) }
    var drawn by remember(mask) { mutableIntStateOf(0) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    fun veiled(x: Int, y: Int) = VEIL.let { (it and 0xFFFFFF) or ((it ushr 24) * (255 - mask[x, y]) / 255 shl 24) }
    LaunchedEffect(mask, ui.strokes) { veil.all(::veiled); drawn++ }
    // the car is what the hand came for: it is seen as big as it can be
    LaunchedEffect(photo, sight.room) {
        val b = mask.box
        if (b != null && sight.room != IntSize.Zero && sight.zoom == 1f) {
            val k = (minOf(photo.width / b.width.toFloat(), photo.height / b.height.toFloat()) * 0.85f).coerceIn(1f, 6f)
            sight.by(Offset.Zero, k, Offset(sight.left + (b.left + b.right) / 2f * sight.scale, sight.top + (b.top + b.bottom) / 2f * sight.scale))
            sight.by(Offset(sight.room.width / 2f - sight.left - (b.left + b.right) / 2f * sight.scale, sight.room.height / 2f - sight.top - (b.top + b.bottom) / 2f * sight.scale), 1f, Offset.Zero)
        }
    }
    Canvas(
        modifier.clipToBounds().testTag(CAR_EDGE).pointerInput(mask) {
            val half = BRUSH.dp.toPx() / 2
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                var last = down.position
                var wipes = false
                var two = false
                fun wipe(to: Offset) {
                    val a = sight.of(last); val b = sight.of(to)
                    studio.stroke(a.x, a.y, b.x, b.y, half / sight.scale, back)?.let { veil.part(it, ::veiled); drawn++ }
                    last = to
                }
                studio.begin()
                do {
                    val e = awaitPointerEvent()
                    if (e.changes.count { it.pressed } > 1) {
                        // the second finger has come: what the first one began was not meant
                        if (wipes) { studio.end(); studio.undo(); wipes = false; studio.begin() }
                        two = true; finger = null
                        sight.by(e.calculatePan(), e.calculateZoom(), e.calculateCentroid())
                    } else if (!two) e.changes.firstOrNull { it.id == down.id }?.let { c ->
                        val far = (c.position - down.position).getDistance() > viewConfiguration.touchSlop / 2
                        if (wipes || far || !c.pressed) { wipes = true; finger = c.position; wipe(c.position) }
                    }
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
                finger = null
                studio.end()
            }
        },
    ) {
        if (drawn >= 0) inSight(sight) { drawBitmap(photo, 0f, 0f, PAINT); veil.draw(this) }
        finger?.let { drawCircle(if (erases) Sand else Lit, BRUSH.dp.toPx() / 2, it, style = Stroke(2.dp.toPx())) }
    }
}
/** how wide the finger wipes, on the screen: nearer it is finer */
private const val BRUSH = 26

/** The two places where it stands, and the plate with its four corners. */
@Composable
private fun Marks(ui: CarUi, studio: CarStudio, modifier: Modifier) {
    val picture = ui.picture ?: return Box(modifier)
    val car = ui.car ?: return Box(modifier)
    val now by rememberUpdatedState(car)
    val sight = remember(picture) { Sight(car.wide, car.high) }
    Canvas(
        modifier.clipToBounds().padding(AROUND.dp).testTag(CAR_MARKS).pointerInput(picture) {
            val reach = AROUND.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                fun far(p: Spot) = hypot(sight.left + p.x * sight.scale - down.position.x, sight.top + p.y * sight.scale - down.position.y)
                val plate = now.plate
                val foot = now.feet.indices.minBy { far(now.feet[it]) }.takeIf { far(now.feet[it]) < reach }
                val corner = plate?.indices?.minBy { far(plate[it]) }?.takeIf { far(plate[it]) < reach * 0.7f && (foot == null || far(plate[it]) < far(now.feet[foot])) }
                val at = sight.of(down.position)
                val whole = plate != null && corner == null && inside(plate, at)
                do {
                    val e = awaitPointerEvent()
                    val by = e.calculatePan() / sight.scale
                    when {
                        e.changes.count { it.pressed } > 1 -> sight.by(e.calculatePan(), e.calculateZoom(), e.calculateCentroid())
                        whole -> studio.plate(null, by.x, by.y)
                        corner != null -> studio.plate(corner, by.x, by.y)
                        foot != null -> now.feet[foot].let { studio.foot(foot, it.x + by.x, it.y + by.y) }
                    }
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
            }
        },
    ) {
        inSight(sight) {
            drawBitmap(picture, null, android.graphics.RectF(0f, 0f, car.wide.toFloat(), car.high.toFloat()), PAINT)
            car.plate?.let { CarArt.plate(this, it) }
        }
        fun at(p: Spot) = Offset(sight.left + p.x * sight.scale, sight.top + p.y * sight.scale)
        car.plate?.let { p ->
            drawPath(Path().apply { p.forEachIndexed { i, s -> at(s).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }, Sand, style = Stroke(1.5.dp.toPx()))
            for (s in p) { drawCircle(Bg, 7.dp.toPx(), at(s)); drawCircle(Sand, 5.dp.toPx(), at(s)) }
        }
        for (s in car.feet) at(s).let { drawCircle(Color.White, 11.dp.toPx(), it, style = Stroke(5.dp.toPx())); drawCircle(Lit, 11.dp.toPx(), it, style = Stroke(3.dp.toPx())); drawCircle(Lit, 2.5.dp.toPx(), it) }
    }
}
/** a finger takes what is so near */
private const val AROUND = 26

/** Is it on this side of all four edges. */
internal fun inside(p: List<Spot>, at: Offset): Boolean {
    val sides = p.indices.map { i -> val a = p[i]; val b = p[(i + 1) % p.size]; (b.x - a.x) * (at.y - a.y) - (b.y - a.y) * (at.x - a.x) }
    return sides.all { it >= 0 } || sides.all { it <= 0 }
}

internal const val CAR_PICK = "car-pick"
internal const val CAR_EDGE = "car-edge"
internal const val CAR_MARKS = "car-marks"
internal const val CAR_SIZE = "car-size"
internal const val CAR_TILT = "car-tilt"
