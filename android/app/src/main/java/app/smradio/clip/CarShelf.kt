package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The listener's own cars (D-263). */
interface CarShelf {
    val cars: StateFlow<MyCars>
    /** Changes what is seen at once; [keep] writes it down. */
    fun set(cars: MyCars)
    fun keep()
    /** False: there is no room for one more, in the list or on the phone. */
    fun add(car: MyCar, picture: Bitmap): Boolean
    fun delete(id: String)
    fun picture(id: String): Bitmap?
}

/**
 * The cars in a folder of their own that is in no backup: the cut pictures and one list of how they stand. The photos
 * they were cut out of are never here.
 */
class CarStore(private val dir: File) : CarShelf {
    private val list = File(dir, "cars.json")
    private val _cars by lazy { MutableStateFlow(read()) }
    override val cars: StateFlow<MyCars> by lazy { _cars.asStateFlow() }

    private fun read(): MyCars {
        if (!list.exists()) return MyCars()
        return try {
            val all = json.decodeFromString<MyCars>(list.readText())
            all.copy(cars = all.cars.filter { it.feet.size in 2..3 && file(it.id).exists() }.map(MyCar::sound).take(MyCar.MOST))
        } catch (e: Exception) {
            if (e !is IOException && e !is SerializationException && e !is IllegalArgumentException) throw e
            DebugLog.w(ClipMaker.TAG, "список своих машин не читается: ${e.javaClass.simpleName}")
            MyCars()
        }
    }

    private fun file(id: String) = File(dir, "$id.png")

    override fun set(cars: MyCars) { _cars.value = cars }

    @Synchronized
    override fun keep() {
        try { dir.mkdirs(); list.writeTextAtomically(json.encodeToString(_cars.value)) } catch (e: IOException) { DebugLog.w(ClipMaker.TAG, "список своих машин не записан: ${e.message}") }
    }

    override fun add(car: MyCar, picture: Bitmap): Boolean {
        if (_cars.value.full) return false
        val to = file(car.id)
        try {
            dir.mkdirs()
            // made anew out of points: nothing of where and when the photo was taken goes along
            to.outputStream().use { if (!picture.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("not written") }
        } catch (e: IOException) {
            DebugLog.w(ClipMaker.TAG, "своя машина не записана: ${e.message}")
            to.delete()
            return false
        }
        set(_cars.value.with(car))
        keep()
        return true
    }

    override fun delete(id: String) {
        set(_cars.value.without(id))
        keep()
        file(id).delete()
    }

    override fun picture(id: String): Bitmap? = BitmapFactory.decodeFile(file(id).path)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun dir(context: Context) = File(context.filesDir, "cars")
        fun picture(context: Context, id: String): Bitmap? = BitmapFactory.decodeFile(File(dir(context), "$id.png").path)
    }
}
