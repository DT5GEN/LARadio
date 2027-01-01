package app.smradio.data

/**
 * The hearts on the screen: of the open country, or of the whole world with the open country first and the others in
 * their order. The choice is shown while there are hearts in two countries; without it the list is of the country.
 */
data class FavoriteList(val stations: List<Station>, val choice: Boolean, val world: Boolean) {
    val shown: Boolean get() = choice || stations.isNotEmpty()

    companion object {
        /** [stations] of every country the phone knows; [order]: the countries as the listener sees them. */
        fun of(stations: List<Station>, favorites: Set<String>, region: String, world: Boolean, order: List<String> = emptyList()): FavoriteList {
            val countries = stations.filter { it.id in favorites }.groupBy { it.region }
            val choice = countries.size > 1
            val here = countries[region].orEmpty()
            if (!choice || !world) return FavoriteList(here, choice, false)
            val rest = (countries.keys - region).sortedBy { id -> order.indexOf(id).let { if (it < 0) Int.MAX_VALUE else it } }
            return FavoriteList(here + rest.flatMap { countries.getValue(it) }, choice, true)
        }
    }
}
