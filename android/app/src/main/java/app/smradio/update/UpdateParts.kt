package app.smradio.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import app.smradio.App
import app.smradio.BuildConfig
import app.smradio.alarm.AlarmRing
import app.smradio.debug.DebugLog
import app.smradio.schedule.nextStart
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

class SharedUpdateStore(context: Context) : UpdateStore {
    private val prefs = context.applicationContext.getSharedPreferences("update", Context.MODE_PRIVATE)
    override var on: Boolean
        get() = prefs.getBoolean("on", true)
        set(v) = prefs.edit { putBoolean("on", v) }
    override var looked: Long
        get() = prefs.getLong("looked", 0)
        set(v) = prefs.edit { putLong("looked", v) }
    override var later: Long
        get() = prefs.getLong("later", 0)
        set(v) = prefs.edit { putLong("later", v) }
    override var known: String?
        get() = prefs.getString("known", null)
        set(v) = prefs.edit { putString("known", v) }
    override var installing: Long
        get() = prefs.getLong("installing", 0)
        // on the disk at once: the app may be closed by the very next step
        set(v) = prefs.edit(commit = true) { putLong("installing", v) }
    /** debug builds only: a made-up version instead of the page of releases */
    var fake: Boolean
        get() = BuildConfig.DEBUG && prefs.getBoolean("fake", false)
        set(v) = prefs.edit { putBoolean("fake", v) }
}

class SystemUpdatePhone(private val app: App) : UpdatePhone {
    private val packages = app.packageManager
    override val version: String = BuildConfig.VERSION_NAME.substringBefore('-')
    override val mine: Installed by lazy { read(packages.getPackageInfo(app.packageName, SIGNERS)) }

    override fun kind(): FileKind = try {
        ZipFile(app.applicationInfo.sourceDir).use { zip -> FileKind.of(zip.entries().asSequence().map { it.name }.asIterable()) }
    } catch (e: Exception) {
        DebugLog.w(Updater.TAG, "не прочитан установленный файл: ${e.message}")
        FileKind.USUAL
    }

    override fun online() = app.container.network.monitor.isOnline
    override fun unmetered() = app.container.network.monitor.isUnmetered
    override fun free(): Long = runCatching { StatFs(app.filesDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
    override fun appIn(file: File): Installed? = runCatching { packages.getPackageArchiveInfo(file.path, SIGNERS)?.let(::read) }.getOrNull()
    override fun mayInstall(): Boolean = packages.canRequestPackageInstalls()
    override fun plays(): Boolean = app.container.sounds.value
    override fun seen(): Boolean = app.seen

    override fun hold(): InstallHold? {
        val now = System.currentTimeMillis()
        val rec = app.container.recording
        val state = rec.recorder.state.value
        return InstallHold.of(
            now, recording = state.recording || state.armed || state.background != null, show = rec.runningShows.running.value.isNotEmpty(), ringing = AlarmRing.now.value != null,
            nextShow = rec.schedule.items.value.filter { it.enabled }.mapNotNull { it.nextStart(now) }.minOrNull(),
            nextAlarm = app.alarms.items.value.filter { it.enabled }.mapNotNull { it.due }.minOrNull(),
        )
    }

    @SuppressLint("RequestInstallPackagesPolicy") // the app is not on Google Play and updates itself
    override fun install(file: File, size: Long) {
        val installer = packages.packageInstaller
        for (old in installer.mySessions) runCatching { installer.abandonSession(old.sessionId) }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(size)
            // without the question of the system, where the app has installed itself before
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("update", 0, size).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // the system writes its answer into the intent
            val changing = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            session.commit(PendingIntent.getBroadcast(app, id, Intent(app, InstallAnswerReceiver::class.java), changing or PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
        }
        DebugLog.i(Updater.TAG, "файл передан системе, сеанс $id")
    }

    private fun read(p: PackageInfo) = Installed(p.packageName, PackageInfoCompat.getLongVersionCode(p), signers(p))

    @Suppress("DEPRECATION") // the only way before Android 9
    private fun signers(p: PackageInfo): Set<String> {
        val keys = (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else null) ?: p.signatures ?: return emptySet()
        return keys.map { k -> MessageDigest.getInstance("SHA-256").digest(k.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    private companion object {
        @Suppress("DEPRECATION")
        val SIGNERS = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES else PackageManager.GET_SIGNATURES
    }
}

fun updater(app: App, store: SharedUpdateStore) = Updater(
    app.container.network.http, store, SystemUpdatePhone(app), File(app.noBackupFilesDir, "update"), app.container.appScope,
    enabled = { !BuildConfig.DEBUG || store.fake },
    fake = { if (store.fake) app.assets.open("update-fake.json").bufferedReader().use { it.readText() }.replace("NEXT", "${BuildConfig.VERSION_CODE + 1}") else null },
    keepAlive = { UpdateService.start(app) },
)
