package app.smradio.skins

import app.smradio.skins.AppIcon.NIGHT
import app.smradio.skins.AppIcon.SUNSET
import org.junit.Assert.assertEquals
import org.junit.Test

/** The picture of the app on the home screen: exactly one of the entries is on, and never none, not for a moment. */
class AppIconTest {
    @Test fun `without a choice, or with an unknown one, it is the sunset`() {
        assertEquals(SUNSET, AppIcon.of(null))
        assertEquals(SUNSET, AppIcon.of("BY_TIME"))
        assertEquals(NIGHT, AppIcon.of("NIGHT"))
    }

    @Test fun `the new one is switched on before the old one goes off`() {
        assertEquals(listOf(NIGHT to true, SUNSET to false), AppIcon.steps(on = setOf(SUNSET), wish = NIGHT))
        assertEquals(listOf(SUNSET to true, NIGHT to false), AppIcon.steps(on = setOf(NIGHT), wish = SUNSET))
    }

    @Test fun `nothing is touched when it is right already`() {
        for (i in AppIcon.entries) assertEquals(emptyList<Pair<AppIcon, Boolean>>(), AppIcon.steps(setOf(i), i))
    }

    @Test fun `two at once or none at all are put right`() {
        assertEquals(listOf(NIGHT to false), AppIcon.steps(setOf(SUNSET, NIGHT), SUNSET))
        assertEquals(listOf(SUNSET to false), AppIcon.steps(setOf(SUNSET, NIGHT), NIGHT))
        assertEquals(listOf(SUNSET to true), AppIcon.steps(emptySet(), SUNSET))
    }
}
