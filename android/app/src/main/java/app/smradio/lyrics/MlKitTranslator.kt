package app.smradio.lyrics

import app.smradio.R
import app.smradio.data.UserError
import app.smradio.text.UiText
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Translation on the phone with Google ML Kit: free, no key, works offline once the language model (~30 MB per
 * language) is downloaded; the first translation into a language downloads it. The source language is detected
 * (English when unsure).
 */
class MlKitTranslator : Translator {
    private val identifier = LanguageIdentification.getClient()
    private val clients = HashMap<Pair<String, String>, com.google.mlkit.nl.translate.Translator>()

    override suspend fun translate(text: String, to: String): String {
        val target = TranslateLanguage.fromLanguageTag(to)
            ?: throw UserError(UiText.res(R.string.translate_unsupported), "язык $to не поддерживается")
        val detected = runCatching { identifier.identifyLanguage(text).await() }.getOrNull()
        val source = detected?.let { TranslateLanguage.fromLanguageTag(it) } ?: TranslateLanguage.ENGLISH
        if (source == target) return text
        val client = synchronized(clients) {
            clients.getOrPut(source to target) {
                Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build())
            }
        }
        client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        return client.translate(text).await()
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}
