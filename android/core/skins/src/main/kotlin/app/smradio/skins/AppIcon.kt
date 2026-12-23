package app.smradio.skins

/** The picture of the app on the home screen; each is an entry of its own in the manifest. */
enum class AppIcon {
    SUNSET,
    NIGHT;

    companion object {
        fun of(name: String?): AppIcon = entries.firstOrNull { it.name == name } ?: SUNSET

        /**
         * What to switch so that only [wish] of the entries is [on]: first the new one on, then the others off. Without
         * an entry, even for a moment, a launcher would take the shortcut away.
         */
        fun steps(on: Set<AppIcon>, wish: AppIcon): List<Pair<AppIcon, Boolean>> =
            (if (wish in on) emptyList() else listOf(wish to true)) + entries.filter { it != wish && it in on }.map { it to false }
    }
}
