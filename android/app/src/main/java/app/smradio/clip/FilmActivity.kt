package app.smradio.clip

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import app.smradio.App
import app.smradio.R
import app.smradio.text.LanguageChoice
import app.smradio.debug.DebugLog
import app.smradio.ui.FilmScreen
import app.smradio.ui.ListenViewModel
import app.smradio.ui.RetroTheme
import app.smradio.ui.SavedLyricsViewModel
import app.smradio.ui.SendViewModel
import app.smradio.ui.TextPages
import app.smradio.ui.UnderSystemBar
import app.smradio.ui.WordsActions
import app.smradio.ui.WordsUi
import java.util.concurrent.Executor

/** Filming oneself in the frame of the video, over the whole screen (D-244). What is filmed stays on the phone. */
class FilmActivity : ComponentActivity() {
    private var stage: FilmStage? = null
    private val clip get() = (application as App).container.clip
    private val model: FilmViewModel by lazy { ViewModelProvider(clip.film, FilmViewModel.factory(application as App, ask!!) { FilmStage(applicationContext) })[FilmViewModel::class.java] }
    private val ask: FilmAsk? get() = clip.ask
    private var allowed by mutableStateOf<Boolean?>(null)
    private var cameras: ProcessCameraProvider? = null
    private val main: Executor by lazy { ContextCompat.getMainExecutor(this) }

    private val askAll = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        DebugLog.i(ClipMaker.TAG, "разрешения: $got")
        got[Manifest.permission.CAMERA]?.let { allowed = it }
        got[Manifest.permission.RECORD_AUDIO]?.let(::heard)
    }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission(), ::heard)
    private val calls by lazy { if (Build.VERSION.SDK_INT >= 31) AudioManager.OnModeChangedListener { if (it != AudioManager.MODE_NORMAL) { DebugLog.i(ClipMaker.TAG, "звонок во время съёмки"); model.leave() } } else null }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(LanguageChoice.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // the process was gone meanwhile: there is nothing to go on with
        val wanted = ask ?: return finish()
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideBars()
        volumeControlStream = AudioManager.STREAM_MUSIC
        val gear = model.gear as FilmStage
        stage = gear
        model.onFile = { f -> SendViewModel.send(this, f)?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() } }
        if (wanted.own == null) {
            allowed = may(Manifest.permission.CAMERA)
            val missing = buildList {
                if (allowed == false) add(Manifest.permission.CAMERA)
                if (clip.wantsMic() && !may(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            }
            if (allowed == false) allowed = null
            // turned over while the phone asks: it asks still
            if (missing.isNotEmpty() && savedInstanceState == null) askAll.launch(missing.toTypedArray())
        }
        ContextCompat.registerReceiver(this, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        listens = true
        setContent {
            RetroTheme {
                val ui by model.state.collectAsState()
                LaunchedEffect(ui.step) {
                    // while it is filmed the screen does not turn over
                    requestedOrientation = if (ui.step == FilmUi.Step.COUNT || ui.step == FilmUi.Step.FILM) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_SENSOR
                }
                val filming = ui.step <= FilmUi.Step.FILM && !ui.given
                LaunchedEffect(allowed, ui.front, filming) { if (filming && allowed == true) camera(ui.front) else cameras?.unbindAll() }
                val listen = viewModel<ListenViewModel>(factory = ListenViewModel.factory(application))
                val texts = viewModel<SavedLyricsViewModel>(factory = SavedLyricsViewModel.factory((application as App).container))
                val actions = remember { WordsActions(model::placeMs, model::alongPlay, model::alongSeek, model::pageBack) }
                UnderSystemBar {
                    TextPages(WordsUi(wanted.rec, ui.text, ui.playing, ui.problem), sync = ui.step == FilmUi.Step.SYNC, find = ui.step == FilmUi.Step.FIND, actions, model::refresh, listen, texts)
                    if (ui.step != FilmUi.Step.SYNC && ui.step != FilmUi.Step.FIND) FilmScreen(
                        ui, model, noCamera = allowed == false, onScreen = gear::screen,
                        onMic = { if (ui.mic) model.mic(false) else if (may(Manifest.permission.RECORD_AUDIO)) model.mic(true) else askMic.launch(Manifest.permission.RECORD_AUDIO) },
                        onClose = ::close, onPart = gear::part,
                    )
                }
            }
        }
        turned()
    }

    private fun hideBars() = WindowCompat.getInsetsController(window, window.decorView).run { systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsetsCompat.Type.systemBars()) }

    /** the question of the phone for the camera brings them back on old phones */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ask != null) hideBars()
    }

    /** headphones are pulled out */
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = model.unplugged() }
    private var listens = false

    override fun onDestroy() {
        if (listens) unregisterReceiver(unplugged)
        super.onDestroy()
    }

    private fun may(what: String) = ContextCompat.checkSelfPermission(this, what) == PackageManager.PERMISSION_GRANTED

    /** The phone was asked for the microphone; refused, the choice is "off" until the button is pressed again. */
    private fun heard(allowed: Boolean) {
        model.mic(allowed)
        if (!allowed) Toast.makeText(this, R.string.film_no_mic, Toast.LENGTH_LONG).show()
    }

    /** By the listener: what is filmed goes away. */
    private fun close() {
        stage = null
        clip.closeFilm()
        finish()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (ask != null) turned()
    }

    @Suppress("DEPRECATION")   // the display of the activity itself is there since Android 11
    private fun turned() {
        stage?.turned((if (Build.VERSION.SDK_INT >= 30) display?.rotation ?: 0 else windowManager.defaultDisplay.rotation) * 90)
        model.look(if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) ClipLook.WIDE else ClipLook.TALL)
    }

    private fun camera(front: Boolean) {
        val gear = stage ?: return
        val coming = ProcessCameraProvider.getInstance(this)
        coming.addListener({
            try {
                val all = coming.get()
                cameras = all
                val wanted = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val chosen = if (all.hasCamera(wanted)) wanted else if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val preview = Preview.Builder().setResolutionSelector(
                    ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(ResolutionStrategy(android.util.Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build(),
                ).build()
                preview.setSurfaceProvider(main) { request ->
                    DebugLog.i(ClipMaker.TAG, "камера: ${request.resolution}")
                    gear.camera(request.resolution.width, request.resolution.height) { surface -> request.provideSurface(surface, main) { gear.cameraGone(surface) } }
                }
                all.unbindAll()
                all.bindToLifecycle(this, chosen, preview)
            } catch (e: Exception) {
                DebugLog.e(ClipMaker.TAG, "камера не открылась: ${e.javaClass.simpleName} ${e.message}")
                allowed = false
            }
        }, main)
    }

    override fun onResume() {
        super.onResume()
        if (ask == null) return
        model.back(); model.looked()
        if (Build.VERSION.SDK_INT >= 31) calls?.let { getSystemService(AudioManager::class.java).addOnModeChangedListener(main, it) }
    }

    override fun onPause() {
        if (stage != null) {
            model.leave()
            if (Build.VERSION.SDK_INT >= 31) calls?.let { getSystemService(AudioManager::class.java).removeOnModeChangedListener(it) }
        }
        super.onPause()
    }

    companion object {
        fun open(context: Context, ask: FilmAsk) {
            (context.applicationContext as App).container.clip.apply { closeFilm(); this.ask = ask }
            again(context)
        }

        /** Back to the filming that was not closed. */
        fun again(context: Context) {
            context.startActivity(Intent(context, FilmActivity::class.java))
        }
    }
}
