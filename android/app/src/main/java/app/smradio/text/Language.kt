package app.smradio.text

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import app.smradio.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/** The languages of the interface; [firstCountries]: the country tabs of a new installation, the first one open. */
enum class Language(val tag: String, val firstCountries: List<String>) {
    RU("ru", listOf("ru", "es", "la")),
    EN("en", listOf("la", "gb", "us")),
    ES("es", listOf("es", "mx", "la")),
    PT("pt", listOf("pt", "br", "la")),
    UK("uk", listOf("ua", "pl", "la")),
    KK("kk", listOf("kz", "ru", "la"));

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        fun of(tag: String?): Language? = entries.find { it.tag == tag }

        /** What the texts of [context] are written in: the texts themselves say it, so dates and names always agree with them. */
        fun of(context: Context): Language = of(context.getString(R.string.language_code)) ?: EN

        /** The language of the first start: what a new installation begins with does not change with a later choice. */
        fun first(context: Context): Language = of(LanguageChoice.store(context).getString(LanguageChoice.FIRST, null)) ?: of(context)

        private val _now = MutableStateFlow(EN)
        /** The language spoken now: what is not a screen (the notification, Android Auto) follows it. */
        val now: StateFlow<Language> = _now.asStateFlow()
        internal fun heard(context: Context) { _now.value = of(context) }
    }
}

/** The language of the texts on the screen. */
@Composable
internal fun language(): Language = Language.of(stringResource(R.string.language_code)) ?: Language.EN

/**
 * The language chosen by the listener. Android 13 and newer keep it themselves, so it is in the settings of the phone
 * too; an older one is told by the app: its resources are set to the language, the screens get a context of their own
 * ([wrap]). It is kept where it can be read before the phone is unlocked: the alarm speaks the same language.
 */
class LanguageChoice(private val app: Application) {
    private val prefs = store(app)

    /** null: as the phone speaks */
    val chosen: Language?
        get() = if (Build.VERSION.SDK_INT >= 33) Language.of(system().applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language) else saved(app)

    fun choose(language: Language?) {
        prefs.edit { putString(CHOSEN, language?.tag.orEmpty()); putLong(INSTALL, installed()) }
        apply(language)
        // newer phones tell it themselves, a moment later
        if (Build.VERSION.SDK_INT < 33) Language.heard(app)
    }

    /**
     * At every start of the process, before anything is written by it. The app spoke only Russian once: who has used it
     * keeps Russian, a new installation speaks as the phone does.
     */
    fun start(unlocked: Boolean) {
        if (!prefs.contains(CHOSEN)) {
            // the files of the app cannot be looked at yet
            if (!unlocked) return
            val before = File(app.filesDir, "logs").exists()
            prefs.edit { putString(FIRST, (if (before) Language.RU else Language.of(app)).tag) }
            choose(if (before) Language.RU else null)
        } else if (Build.VERSION.SDK_INT < 33) apply(saved(app))
        // brought to another phone by a backup: the phone does not know the choice yet
        else if (prefs.getLong(INSTALL, 0) != installed()) choose(saved(app))
        else prefs.edit { putString(CHOSEN, chosen?.tag.orEmpty()) }
    }

    /** The phone has changed its settings: an older one has set the resources back to its own language. */
    fun changed() { if (Build.VERSION.SDK_INT < 33) apply(saved(app)); Language.heard(app) }

    private fun apply(language: Language?) {
        if (Build.VERSION.SDK_INT >= 33) system().applicationLocales = language?.let { LocaleList(it.locale) } ?: LocaleList.getEmptyLocaleList()
        else {
            val locales = language?.let { LocaleList(it.locale) } ?: Resources.getSystem().configuration.locales
            // the services and the receivers share these resources
            @Suppress("DEPRECATION")
            app.resources.updateConfiguration(Configuration(app.resources.configuration).apply { setLocales(locales) }, app.resources.displayMetrics)
        }
    }

    @RequiresApi(33) private fun system() = app.getSystemService(LocaleManager::class.java)

    private fun installed(): Long = app.packageManager.getPackageInfo(app.packageName, 0).firstInstallTime

    companion object {
        const val STORE = "language"
        internal const val FIRST = "first"
        private const val CHOSEN = "chosen"
        private const val INSTALL = "install"

        internal fun store(context: Context) = context.createDeviceProtectedStorageContext().getSharedPreferences(STORE, Context.MODE_PRIVATE)
        private fun saved(context: Context) = Language.of(store(context).getString(CHOSEN, null))

        /** The context of a screen on a phone older than Android 13. */
        fun wrap(base: Context): Context {
            val language = if (Build.VERSION.SDK_INT >= 33) null else saved(base)
            return if (language == null) base else base.speaking(language)
        }
    }
}

/** The same context with the texts of [language]. */
fun Context.speaking(language: Language): Context =
    createConfigurationContext(Configuration(resources.configuration).apply { setLocales(LocaleList(language.locale)) })
