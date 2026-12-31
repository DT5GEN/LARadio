package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Finds the things in a photo, on the phone itself: the photo goes nowhere (D-263). */
interface CarCutter {
    /** False: this phone has no services of Google, or what finds the things did not come from them. */
    suspend fun ready(onPart: (Int) -> Unit = {}): Boolean
    suspend fun things(photo: Bitmap): List<CutMask>
}

/** ML Kit; the services of Google bring its model once, afterwards it needs no network. */
internal class SubjectCutter(private val context: Context) : CarCutter {
    private val finder by lazy {
        SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableMultipleSubjects(SubjectSegmenterOptions.SubjectResultOptions.Builder().enableConfidenceMask().build()).build())
    }

    override suspend fun ready(onPart: (Int) -> Unit): Boolean {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return false
        val modules = ModuleInstall.getClient(context)
        if (modules.areModulesAvailable(finder).await().areModulesAvailable()) return true
        val end = CompletableDeferred<Boolean>()
        val ear = InstallStatusListener { s ->
            s.progressInfo?.let { if (it.totalBytesToDownload > 0) onPart((it.bytesDownloaded * 100 / it.totalBytesToDownload).toInt()) }
            when (s.installState) {
                InstallState.STATE_COMPLETED -> end.complete(true)
                InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> end.complete(false)
                else -> Unit
            }
        }
        return try {
            if (modules.installModules(ModuleInstallRequest.newBuilder().addApi(finder).setListener(ear).build()).await().areModulesAlreadyInstalled()) true
            else withTimeoutOrNull(MOST_MS) { end.await() } ?: false
        } finally { modules.unregisterListener(ear) }
    }

    override suspend fun things(photo: Bitmap): List<CutMask> = finder.process(InputImage.fromBitmap(photo, 0)).await().subjects.map { s ->
        val seen = s.confidenceMask ?: throw IOException("a thing without its outline")
        seen.rewind()
        val mask = CutMask(photo.width, photo.height)
        for (y in 0 until s.height) for (x in 0 until s.width) mask[s.startX + x, s.startY + y] = (seen.get() * 255).toInt().coerceIn(0, 255)
        mask
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(IOException(it.message, it)) }
        addOnCanceledListener { c.cancel() }
    }

    private companion object { const val MOST_MS = 180_000L }
}
