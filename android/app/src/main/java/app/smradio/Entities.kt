package app.smradio

/** Station titles sometimes arrive HTML-escaped ("We&#8217;re Live", "Rock &amp; Roll"): show the real characters. */
fun decodeEntities(s: String): String {
    if (!s.contains('&')) return s
    return try {
        android.text.Html.fromHtml(s, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
    } catch (_: Throwable) {
        s
    }
}
